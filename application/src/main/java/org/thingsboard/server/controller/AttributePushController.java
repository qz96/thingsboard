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
package org.thingsboard.server.controller;

import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.service.attributepush.AttributePushService;
import org.thingsboard.server.service.attributepush.model.AttributePushDeviceFilter;
import org.thingsboard.server.service.attributepush.model.AttributePushTask;
import org.thingsboard.server.service.attributepush.model.AttributePushTaskItem;
import org.thingsboard.server.service.attributepush.model.CreateAttributePushTaskRequest;
import org.thingsboard.server.service.security.model.SecurityUser;

import java.util.List;
import java.util.UUID;

/**
 * 属性下发（设备配置下发）接口。
 * <p>
 * 路由前缀 /api/attributePush，独立于既有接口。写操作仅限租户管理员（TENANT_ADMIN），
 * 查询允许租户管理员/租户查看者。任务与记录均按当前租户隔离。
 */
@RestController
@RequestMapping("/api/attributePush")
@RequiredArgsConstructor
@Slf4j
public class AttributePushController extends BaseController {

    private final AttributePushService attributePushService;

    /**
     * 预览：按筛选条件统计命中设备数并返回前 N 台设备（默认 20）。
     */
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'TENANT_VIEWER')")
    @PostMapping("/preview")
    public AttributePushService.PreviewResult preview(@RequestBody AttributePushDeviceFilter filter,
                                                      @RequestParam(defaultValue = "20") int sampleLimit) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        filter.setTenantId(user.getTenantId());
        return attributePushService.preview(user.getTenantId(), filter, sampleLimit);
    }

    /**
     * 预览：按筛选条件分页查询命中设备列表（page 从 1 开始）。
     */
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'TENANT_VIEWER')")
    @PostMapping(value = "/preview/devices", params = {"pageSize", "page"})
    public PageData<AttributePushService.DevicePageItem> previewDevices(@RequestBody AttributePushDeviceFilter filter,
                                                                        @RequestParam int pageSize,
                                                                        @RequestParam int page) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        filter.setTenantId(user.getTenantId());
        return attributePushService.previewDevices(user.getTenantId(), filter, pageSize, page);
    }

    /**
     * 创建任务并异步执行。
     */
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @PostMapping("/task")
    public AttributePushTask createTask(@RequestBody CreateAttributePushTaskRequest request) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        if (request.getDeviceFilter() != null) {
            request.getDeviceFilter().setTenantId(user.getTenantId());
        }
        return attributePushService.createTask(user.getTenantId(), user.getEmail(), request);
    }

    /**
     * 任务分页列表。
     */
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'TENANT_VIEWER')")
    @GetMapping(value = "/tasks", params = {"pageSize", "page"})
    public PageData<AttributePushTask> listTasks(@RequestParam int pageSize,
                                                 @RequestParam int page,
                                                 @RequestParam(required = false) String textSearch) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        PageLink pageLink = createPageLink(pageSize, page, textSearch, "createdTime", "DESC");
        return attributePushService.listTasks(user.getTenantId(), pageLink);
    }

    /**
     * 任务详情（含进度统计）。
     */
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'TENANT_VIEWER')")
    @GetMapping("/task/{taskId}")
    public AttributePushTask getTask(@PathVariable UUID taskId) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        return checkNotNull(attributePushService.getTask(user.getTenantId(), taskId));
    }

    /**
     * 逐设备记录分页，可按状态过滤（0=待执行 1=执行中 2=成功 3=失败）。
     */
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'TENANT_VIEWER')")
    @GetMapping(value = "/task/{taskId}/items", params = {"pageSize", "page"})
    public PageData<AttributePushTaskItem> listItems(@PathVariable UUID taskId,
                                                     @RequestParam int pageSize,
                                                     @RequestParam int page,
                                                     @RequestParam(required = false) Integer status) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        PageLink pageLink = createPageLink(pageSize, page, null, "deviceName", "ASC");
        return attributePushService.listItems(user.getTenantId(), taskId, status, pageLink);
    }

    /**
     * 重发该任务全部失败设备（仅租户管理员）。
     */
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @PostMapping("/task/{taskId}/retry")
    public AttributePushTask retryAllFailed(@PathVariable UUID taskId) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        return attributePushService.retry(user.getTenantId(), taskId, null);
    }

    /**
     * 重发勾选的失败设备（仅租户管理员），入参为明细 id 列表。
     */
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @PostMapping("/task/{taskId}/retryDevices")
    public AttributePushTask retryDevices(@PathVariable UUID taskId,
                                          @RequestBody List<UUID> itemIds) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        return attributePushService.retry(user.getTenantId(), taskId, itemIds);
    }

    /**
     * 删除任务（级联删除明细）。
     */
    @PreAuthorize("hasAuthority('TENANT_ADMIN')")
    @DeleteMapping("/task/{taskId}")
    public void deleteTask(@PathVariable UUID taskId) throws ThingsboardException {
        SecurityUser user = getCurrentUser();
        attributePushService.deleteTask(user.getTenantId(), taskId);
    }

}
