/**
 * Copyright © 2016-2025 The Thingsboard Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.thingsboard.server.service.attributepush;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.google.common.util.concurrent.FutureCallback;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.thingsboard.rule.engine.api.AttributesSaveRequest;
import org.thingsboard.server.common.adaptor.JsonConverter;
import org.thingsboard.server.common.data.AttributeScope;
import org.thingsboard.server.common.data.DeviceInfo;
import org.thingsboard.server.common.data.DeviceInfoFilter;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.kv.AttributeKvEntry;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.page.SortOrder;
import org.thingsboard.server.dao.device.DeviceService;
import org.thingsboard.server.dao.attributes.AttributesService;
import org.thingsboard.server.service.attributepush.model.AttributePushDeviceFilter;
import org.thingsboard.server.service.attributepush.model.AttributePushTask;
import org.thingsboard.server.service.attributepush.model.AttributePushTaskItem;
import org.thingsboard.server.service.attributepush.model.CreateAttributePushTaskRequest;
import org.thingsboard.server.service.telemetry.InternalTelemetryService;
import org.thingsboard.server.exception.DataValidationException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 属性下发（设备配置下发）核心服务。
 * <p>
 * 职责：
 * <ol>
 *     <li>按筛选条件枚举目标设备，创建任务并快照逐设备记录；</li>
 *     <li>异步执行：批次限速逐台写入属性（共享属性写入后由平台向在线设备推送、离线设备订阅后补推）；</li>
 *     <li>失败重发：仅重置失败明细为待执行并复跑，成功项不动；</li>
 *     <li>任务串行：租户级同时只允许一个执行中任务（全局单线程任务队列，跨租户排队）。</li>
 * </ol>
 * 执行语义：明细置"成功"表示平台已接受并入库/已推送；设备是否实际应用由设备端回写的
 * configApplied/configVersion 客户端属性体现（见《下端设备配置能力对接文档》）。
 */
@Service
@Slf4j
public class AttributePushService {

    private static final int DEVICE_ENUM_PAGE_SIZE = 1000;

    @Value("${attributes.push.batch-size:50}")
    private int batchSize;

    @Value("${attributes.push.batch-interval-ms:200}")
    private long batchIntervalMs;

    @Value("${attributes.push.write-pool-size:10}")
    private int writePoolSize;

    private final AttributePushDao dao;
    private final DeviceService deviceService;
    private final AttributesService attributesService;
    private final InternalTelemetryService tsSubService;

    /**
     * 任务队列：单线程串行执行任务，避免通知风暴叠加。
     */
    private final ExecutorService taskQueue = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "attribute-push-task-queue");
        t.setDaemon(true);
        return t;
    });

    /**
     * 单任务内的逐设备写入线程池。
     */
    private ExecutorService writePool;

    /**
     * 已入队/执行中的任务集合，防止重复入队。
     */
    private final Set<UUID> queuedTasks = ConcurrentHashMap.newKeySet();

    private final AtomicBoolean recoveryDone = new AtomicBoolean(false);

    @Autowired
    public AttributePushService(AttributePushDao dao,
                                DeviceService deviceService,
                                AttributesService attributesService,
                                InternalTelemetryService tsSubService,
                                @Value("${attributes.push.write-pool-size:10}") int writePoolSize) {
        this.dao = dao;
        this.deviceService = deviceService;
        this.attributesService = attributesService;
        this.tsSubService = tsSubService;
        this.writePool = Executors.newFixedThreadPool(writePoolSize, r -> {
            Thread t = new Thread(r, "attribute-push-writer");
            t.setDaemon(true);
            return t;
        });
    }

    // ==================== 预览 ====================

    public PreviewResult preview(TenantId tenantId, AttributePushDeviceFilter filter, int sampleLimit) {
        DeviceInfoFilter diFilter = toDeviceInfoFilter(tenantId, filter);
        PageData<DeviceInfo> page = deviceService.findDeviceInfosByFilter(diFilter, toPageLink(sampleLimit, 1, filter.getTextSearch()));
        List<PreviewResult.DeviceBrief> sample = new ArrayList<>();
        for (DeviceInfo d : page.getData()) {
            sample.add(new PreviewResult.DeviceBrief(d.getId().getId(), d.getName()));
        }
        return new PreviewResult(page.getTotalElements(), sample);
    }

    /**
     * 预览：按筛选条件分页查询命中设备列表（page 从 1 开始）。
     */
    public PageData<DevicePageItem> previewDevices(TenantId tenantId, AttributePushDeviceFilter filter, int pageSize, int page) {
        DeviceInfoFilter diFilter = toDeviceInfoFilter(tenantId, filter);
        PageData<DeviceInfo> pd = deviceService.findDeviceInfosByFilter(diFilter, toPageLink(pageSize, page, filter.getTextSearch()));
        List<DevicePageItem> rows = new ArrayList<>();
        for (DeviceInfo d : pd.getData()) {
            rows.add(new DevicePageItem(d.getId().getId(), d.getName(), d.getLabel(), d.isActive(), d.getDeviceProfileName()));
        }
        return new PageData<>(rows, pd.getTotalPages(), pd.getTotalElements(), pd.hasNext());
    }

    // ==================== 创建任务 ====================

    public AttributePushTask createTask(TenantId tenantId, String creator, CreateAttributePushTaskRequest request) {
        validateScope(request.getScope());
        JsonNode attributes = request.getAttributes();
        if (attributes == null || !attributes.isObject() || attributes.isEmpty()) {
            throw new DataValidationException("attributes must be a non-empty JSON object");
        }
        // onlyKeys 与属性 key 无交集时任务注定全失败，创建阶段直接拒绝
        if (request.getOnlyKeys() != null && !request.getOnlyKeys().isEmpty()) {
            Set<String> attrKeys = new java.util.HashSet<>();
            attributes.fieldNames().forEachRemaining(attrKeys::add);
            boolean anyMatch = request.getOnlyKeys().stream().anyMatch(attrKeys::contains);
            if (!anyMatch) {
                throw new DataValidationException("onlyKeys " + request.getOnlyKeys()
                        + " do not match any attribute key " + attrKeys
                        + ", no attributes left after onlyKeys filter");
            }
        }
        AttributePushDeviceFilter filter = request.getDeviceFilter();
        if (filter == null) {
            throw new DataValidationException("deviceFilter is required");
        }

        // 任务创建时快照目标设备列表，执行期间设备增删不影响任务
        List<DeviceInfo> devices = new ArrayList<>();
        int page = 1;
        DeviceInfoFilter diFilter = toDeviceInfoFilter(tenantId, filter);
        while (true) {
            PageData<DeviceInfo> pd = deviceService.findDeviceInfosByFilter(diFilter, toPageLink(DEVICE_ENUM_PAGE_SIZE, page, filter.getTextSearch()));
            devices.addAll(pd.getData());
            if (!pd.hasNext()) {
                break;
            }
            page++;
        }
        if (devices.isEmpty()) {
            throw new DataValidationException("No devices matched the given filter");
        }

        long ts = System.currentTimeMillis();
        AttributePushTask task = new AttributePushTask();
        task.setId(UUID.randomUUID());
        task.setTenantId(tenantId.getId());
        task.setName(request.getName() == null || request.getName().isBlank() ? "属性下发 " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(new java.util.Date(ts)) : request.getName());
        task.setScope(request.getScope());
        task.setAttributes(attributes);
        task.setDeviceFilter(toJsonNode(filter));
        task.setOnlyKeys(request.getOnlyKeys() == null || request.getOnlyKeys().isEmpty() ? null
                : new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(request.getOnlyKeys()));
        task.setAutoIncVersion(Boolean.TRUE.equals(request.getAutoIncVersion()));
        task.setTotalCnt(devices.size());
        task.setStatus(0);
        task.setCreator(creator);
        task.setCreatedTime(ts);

        dao.insertTask(task);

        List<AttributePushTaskItem> items = new ArrayList<>();
        for (DeviceInfo d : devices) {
            AttributePushTaskItem item = new AttributePushTaskItem();
            item.setId(UUID.randomUUID());
            item.setTaskId(task.getId());
            item.setTenantId(tenantId.getId());
            item.setDeviceId(d.getId().getId());
            item.setDeviceName(d.getName());
            item.setStatus(0);
            item.setCreatedTime(ts);
            items.add(item);
        }
        // 分批插入，避免单条 SQL 参数过大
        for (int i = 0; i < items.size(); i += 500) {
            dao.insertItems(items.subList(i, Math.min(i + 500, items.size())));
        }

        submitTask(task.getId());
        log.info("Attribute push task [{}] created for {} devices (scope: {})", task.getId(), devices.size(), task.getScope());
        return dao.getTask(tenantId, task.getId());
    }

    // ==================== 执行 ====================

    private void submitTask(UUID taskId) {
        if (!queuedTasks.add(taskId)) {
            return;
        }
        taskQueue.submit(() -> {
            try {
                executeTask(taskId);
            } catch (Exception e) {
                log.error("Failed to execute attribute push task [{}]", taskId, e);
            } finally {
                queuedTasks.remove(taskId);
            }
        });
    }

    private void executeTask(UUID taskId) {
        long ts = System.currentTimeMillis();
        dao.updateTaskStatus(taskId, 1, ts);
        log.info("Attribute push task [{}] execution started", taskId);
        try {
            while (true) {
                List<AttributePushTaskItem> items = dao.getPendingItems(taskId, batchSize);
                if (items.isEmpty()) {
                    break;
                }
                AttributePushTask task = dao.getTaskInternal(taskId);
                if (task == null) {
                    // 任务被删除，中止
                    log.warn("Attribute push task [{}] deleted during execution, abort", taskId);
                    return;
                }
                CountDownLatch latch = new CountDownLatch(items.size());
                for (AttributePushTaskItem item : items) {
                    writePool.submit(() -> {
                        try {
                            writeDevice(task, item);
                        } catch (Exception e) {
                            dao.setItemStatus(item.getId(), taskId, 3, truncate(e.getMessage()), System.currentTimeMillis());
                            log.debug("Device [{}] write failed for task [{}]: {}", item.getDeviceId(), taskId, e.getMessage());
                        } finally {
                            latch.countDown();
                        }
                    });
                }
                if (!latch.await(10, TimeUnit.MINUTES)) {
                    log.warn("Attribute push task [{}] batch timeout, continue with next batch", taskId);
                }
                dao.updateTaskCounts(taskId, System.currentTimeMillis());
                Thread.sleep(batchIntervalMs);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Attribute push task [{}] interrupted", taskId);
        } finally {
            dao.updateTaskCounts(taskId, System.currentTimeMillis());
            dao.updateTaskStatus(taskId, 2, System.currentTimeMillis());
            log.info("Attribute push task [{}] execution finished", taskId);
        }
    }

    /**
     * 单台设备写入：按任务配置组装属性 JSON 后走平台标准 saveAttributes 链路。
     * 所有异常均在本方法内消化（明细置失败），不向调用方抛出。
     */
    private void writeDevice(AttributePushTask task, AttributePushTaskItem item) {
        try {
            ObjectNode attrs = task.getAttributes() != null && task.getAttributes().isObject()
                    ? ((ObjectNode) task.getAttributes()).deepCopy() : null;
            if (attrs == null || attrs.isEmpty()) {
                dao.setItemStatus(item.getId(), task.getId(), 3, "task attributes missing", System.currentTimeMillis());
                return;
            }
            JsonNode onlyKeys = task.getOnlyKeys();
            if (onlyKeys != null && onlyKeys.isArray() && !onlyKeys.isEmpty()) {
                Set<String> keep = new java.util.HashSet<>();
                for (JsonNode k : onlyKeys) {
                    keep.add(k.asText());
                }
                List<String> toRemove = new ArrayList<>();
                for (java.util.Iterator<String> it = attrs.fieldNames(); it.hasNext(); ) {
                    String k = it.next();
                    if (!keep.contains(k)) {
                        toRemove.add(k);
                    }
                }
                toRemove.forEach(attrs::remove);
                if (attrs.isEmpty()) {
                    dao.setItemStatus(item.getId(), task.getId(), 3, "no attributes left after onlyKeys filter", System.currentTimeMillis());
                    return;
                }
            }
            AttributeScope scope = AttributeScope.valueOf(task.getScope());
            TenantId deviceTenant = TenantId.fromUUID(task.getTenantId());
            DeviceId deviceId = new DeviceId(item.getDeviceId());
            if (task.isAutoIncVersion() && attrs.has("configVersion")) {
                long next = readCurrentVersion(deviceTenant, deviceId, scope) + 1;
                attrs.put("configVersion", next);
            }

            JsonElement gsonObj = JsonParser.parseString(attrs.toString());
            List<org.thingsboard.server.common.data.kv.AttributeKvEntry> entries =
                    JsonConverter.convertToAttributes(gsonObj, System.currentTimeMillis());

            tsSubService.saveAttributes(AttributesSaveRequest.builder()
                    .tenantId(deviceTenant)
                    .entityId(deviceId)
                    .scope(scope)
                    .entries(entries)
                    .callback(new FutureCallback<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            dao.setItemStatus(item.getId(), task.getId(), 2, null, System.currentTimeMillis());
                        }

                        @Override
                        public void onFailure(Throwable t) {
                            dao.setItemStatus(item.getId(), task.getId(), 3, truncate(t.getMessage()), System.currentTimeMillis());
                        }
                    })
                    .build());
        } catch (Exception e) {
            dao.setItemStatus(item.getId(), task.getId(), 3, truncate(e.getMessage()), System.currentTimeMillis());
        }
    }

    /**
     * 读取设备当前 configVersion（阻塞读取，仅在写入线程池内调用）。
     */
    private long readCurrentVersion(TenantId tenantId, DeviceId deviceId, AttributeScope scope) throws Exception {
        Optional<AttributeKvEntry> opt = attributesService
                .find(tenantId, deviceId, scope, "configVersion")
                .get(10, TimeUnit.SECONDS);
        if (opt == null || !opt.isPresent()) {
            return 0;
        }
        Optional<Long> longValue = opt.get().getLongValue();
        return longValue.isPresent() ? longValue.get() : 0;
    }

    // ==================== 查询与删除 ====================

    public AttributePushTask getTask(TenantId tenantId, UUID taskId) {
        return dao.getTask(tenantId, taskId);
    }

    public PageData<AttributePushTask> listTasks(TenantId tenantId, PageLink pageLink) {
        return dao.listTasks(tenantId, PageRequest.of(pageLink.getPage(), pageLink.getPageSize()),
                pageLink.getTextSearch());
    }

    public PageData<AttributePushTaskItem> listItems(TenantId tenantId, UUID taskId, Integer status, PageLink pageLink) {
        return dao.listItems(tenantId, taskId, status,
                PageRequest.of(pageLink.getPage(), pageLink.getPageSize()));
    }

    public void deleteTask(TenantId tenantId, UUID taskId) {
        AttributePushTask task = dao.getTask(tenantId, taskId);
        if (task == null) {
            throw new DataValidationException("Task not found");
        }
        if (task.getStatus() == 1) {
            throw new DataValidationException("Task is running, cannot delete");
        }
        dao.deleteTask(tenantId, taskId);
        log.info("Attribute push task [{}] deleted", taskId);
    }

    // ==================== 重发 ====================

    public AttributePushTask retry(TenantId tenantId, UUID taskId, List<UUID> itemIds) {
        AttributePushTask task = dao.getTask(tenantId, taskId);
        if (task == null) {
            throw new DataValidationException("Task not found");
        }
        if (task.getStatus() == 1) {
            throw new DataValidationException("Task is running, retry is not allowed");
        }
        dao.resetFailedItems(taskId, itemIds, System.currentTimeMillis());
        dao.updateTaskStatus(taskId, 1, System.currentTimeMillis());
        submitTask(taskId);
        return dao.getTask(tenantId, taskId);
    }

    /**
     * 应用重启后恢复被中断的任务（status=1 且仍有待执行明细），最多尝试一次。
     */
    public void recoverInterruptedTasks() {
        if (!recoveryDone.compareAndSet(false, true)) {
            return;
        }
        try {
            // 全租户扫描一次：status=1 且存在待执行明细的任务重新入队
            List<UUID> taskIds = dao.listInterruptedTasks();
            for (UUID taskId : taskIds) {
                log.info("Recovering interrupted attribute push task [{}]", taskId);
                submitTask(taskId);
            }
        } catch (Exception e) {
            log.warn("Failed to recover interrupted attribute push tasks", e);
        }
    }

    // ==================== 工具 ====================

    private DeviceInfoFilter toDeviceInfoFilter(TenantId tenantId, AttributePushDeviceFilter filter) {
        DeviceInfoFilter.DeviceInfoFilterBuilder builder = DeviceInfoFilter.builder();
        builder.tenantId(tenantId);
        if (filter.getCustomerId() != null) {
            builder.customerId(filter.getCustomerId());
        }
        if (filter.getType() != null && !filter.getType().isBlank()) {
            builder.type(filter.getType());
        } else if (filter.getDeviceProfileId() != null) {
            builder.deviceProfileId(filter.getDeviceProfileId());
        }
        builder.active(filter.getActive());
        return builder.build();
    }

    private PageLink toPageLink(int pageSize, int page, String textSearch) {
        return new PageLink(pageSize, page - 1, textSearch, new SortOrder("createdTime", SortOrder.Direction.DESC));
    }

    private JsonNode toJsonNode(AttributePushDeviceFilter filter) {
        return new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(filter);
    }

    private void validateScope(String scope) {
        if (!AttributeScope.SERVER_SCOPE.name().equals(scope) && !AttributeScope.SHARED_SCOPE.name().equals(scope)) {
            throw new DataValidationException("Invalid scope: " + scope + " (only SHARED_SCOPE / SERVER_SCOPE allowed)");
        }
    }

    private static String truncate(String msg) {
        if (msg == null) {
            return "unknown error";
        }
        return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
    }

    @PreDestroy
    public void shutdown() {
        taskQueue.shutdownNow();
        writePool.shutdownNow();
    }

    // ==================== 结果模型 ====================

    public record PreviewResult(long totalCnt, List<DeviceBrief> devices) {

        public record DeviceBrief(UUID id, String name) {
        }

    }

    public record DevicePageItem(UUID id, String name, String label, boolean active, String deviceProfileName) {
    }

}
