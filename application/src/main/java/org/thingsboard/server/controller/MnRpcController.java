// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
package org.thingsboard.server.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.thingsboard.common.util.JacksonUtil;
import org.thingsboard.server.common.data.EntityType;
import org.thingsboard.server.common.data.StringUtils;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.query.EntityData;
import org.thingsboard.server.common.data.query.EntityDataPageLink;
import org.thingsboard.server.common.data.query.EntityDataQuery;
import org.thingsboard.server.common.data.query.EntityKey;
import org.thingsboard.server.common.data.query.EntityKeyType;
import org.thingsboard.server.common.data.query.EntityKeyValueType;
import org.thingsboard.server.common.data.query.EntityTypeFilter;
import org.thingsboard.server.common.data.query.FilterPredicateValue;
import org.thingsboard.server.common.data.query.KeyFilter;
import org.thingsboard.server.common.data.query.StringFilterPredicate;
import org.thingsboard.server.config.annotations.ApiOperation;
import org.thingsboard.server.queue.util.TbCoreComponent;
import org.thingsboard.server.service.query.EntityQueryService;

import java.time.Duration;
import java.util.List;

/**
 * 按 MN 反控设备的入口，供排水平台等外部系统使用。
 * <p>
 * 设备在 ThingsBoard 中的名称与 MN 不一致，MN 保存在设备的服务端属性（SERVER_SCOPE）中，
 * 因此这里先按属性值定位 deviceId，再复用 {@link AbstractRpcController} 的 RPC 下发逻辑，
 * 使外部系统只需知道 MN，无需维护 deviceId 映射，也无需为每个账号配置 API Key。
 * <p>
 * 鉴权说明：沿用平台全局 JWT 过滤器，可直接使用 {@code POST /api/noauth/iot/exchange} 换取的令牌，
 * 请求头为 {@code X-Authorization: Bearer <token>}。
 */
@RestController
@TbCoreComponent
@RequestMapping("/api/mn")
@RequiredArgsConstructor
@Slf4j
public class MnRpcController extends AbstractRpcController {

    /** MN 所在的属性键，固定为服务端属性 */
    static final String MN_ATTRIBUTE_KEY = "mn";
    private static final int MAX_MN_LENGTH = 32;

    private final EntityQueryService entityQueryService;

    /** mn -> deviceId 正向缓存，避免每次反控都查询属性表 */
    private final Cache<String, DeviceId> mnDeviceCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(5))
            .build();

    /** 不存在的 mn 做短时负缓存，防止无效 MN 反复穿透到数据库 */
    private final Cache<String, Boolean> missingMnCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofSeconds(30))
            .build();

    @ApiOperation(value = "按 MN 下发双向 RPC (mnTwoWayRpc)",
            notes = "根据设备的服务端属性 mn 定位设备并下发 RPC 请求，等待设备回包后返回。" +
                    " 请求体与 POST /api/rpc/twoway/{deviceId} 完全一致。" +
                    " 设备未连接返回 504，设备回包非 JSON 返回 406。")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @PostMapping("/{mn}/rpc/twoway")
    public DeferredResult<ResponseEntity> mnTwoWayRpc(@PathVariable("mn") String mn,
                                                      @RequestBody String requestBody) throws ThingsboardException {
        validateRpcBody(requestBody);
        DeviceId deviceId = resolveDeviceIdByMn(mn);
        return handleDeviceRPCRequest(false, deviceId, requestBody,
                HttpStatus.GATEWAY_TIMEOUT, HttpStatus.GATEWAY_TIMEOUT);
    }

    @ApiOperation(value = "按 MN 下发单向 RPC (mnOneWayRpc)",
            notes = "根据设备的服务端属性 mn 定位设备并下发 RPC 请求，不等待设备回包。" +
                    " 请求体与 POST /api/rpc/oneway/{deviceId} 完全一致。" +
                    " 返回 200 仅表示已投递到设备连接，不代表设备已执行。")
    @PreAuthorize("hasAnyAuthority('TENANT_ADMIN', 'CUSTOMER_USER')")
    @PostMapping("/{mn}/rpc/oneway")
    public DeferredResult<ResponseEntity> mnOneWayRpc(@PathVariable("mn") String mn,
                                                      @RequestBody String requestBody) throws ThingsboardException {
        validateRpcBody(requestBody);
        DeviceId deviceId = resolveDeviceIdByMn(mn);
        return handleDeviceRPCRequest(true, deviceId, requestBody,
                HttpStatus.GATEWAY_TIMEOUT, HttpStatus.GATEWAY_TIMEOUT);
    }

    /**
     * 提前校验请求体，避免缺少 method 时由父类解析出空指针（返回 500 而不是 400）。
     */
    private void validateRpcBody(String requestBody) throws ThingsboardException {
        JsonNode body;
        try {
            body = JacksonUtil.toJsonNode(requestBody);
        } catch (IllegalArgumentException e) {
            throw new ThingsboardException("Invalid request body", e, ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (body == null || !body.hasNonNull("method")) {
            throw new ThingsboardException("Request body must contain 'method'", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
    }

    /**
     * 按服务端属性 mn 等值查询设备。
     * 查询走 EntityQueryService，结果会按当前用户的设备权限过滤，天然限制在令牌所属租户内。
     */
    private DeviceId resolveDeviceIdByMn(String mn) throws ThingsboardException {
        if (StringUtils.isBlank(mn) || mn.length() > MAX_MN_LENGTH) {
            throw new ThingsboardException("Invalid mn", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        DeviceId cached = mnDeviceCache.getIfPresent(mn);
        if (cached != null) {
            return cached;
        }
        if (Boolean.TRUE.equals(missingMnCache.getIfPresent(mn))) {
            throw deviceNotFound(mn);
        }

        EntityTypeFilter entityFilter = new EntityTypeFilter();
        entityFilter.setEntityType(EntityType.DEVICE);

        StringFilterPredicate predicate = new StringFilterPredicate();
        predicate.setOperation(StringFilterPredicate.StringOperation.EQUAL);
        predicate.setIgnoreCase(false);
        predicate.setValue(new FilterPredicateValue<>(mn));

        KeyFilter keyFilter = new KeyFilter();
        keyFilter.setKey(new EntityKey(EntityKeyType.SERVER_ATTRIBUTE, MN_ATTRIBUTE_KEY));
        keyFilter.setValueType(EntityKeyValueType.STRING);
        keyFilter.setPredicate(predicate);

        EntityDataQuery query = new EntityDataQuery(entityFilter,
                // 取 2 条用于识别重复 MN，避免"随便取第一条"导致控制到错误设备
                new EntityDataPageLink(2, 0, null, null),
                null, null, List.of(keyFilter));

        PageData<EntityData> page = entityQueryService.findEntityDataByQuery(getCurrentUser(), query);
        List<EntityData> data = page == null ? null : page.getData();
        if (data == null || data.isEmpty()) {
            missingMnCache.put(mn, true);
            throw deviceNotFound(mn);
        }
        if (data.size() > 1) {
            log.warn("Found {} devices with mn [{}], refuse to send RPC", data.size(), mn);
            throw new ThingsboardException("Duplicate devices found for mn [" + mn + "]",
                    ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }

        DeviceId deviceId = new DeviceId(data.get(0).getEntityId().getId());
        mnDeviceCache.put(mn, deviceId);
        return deviceId;
    }

    private ThingsboardException deviceNotFound(String mn) {
        return new ThingsboardException("Device with mn [" + mn + "] is not found", ThingsboardErrorCode.ITEM_NOT_FOUND);
    }

}
