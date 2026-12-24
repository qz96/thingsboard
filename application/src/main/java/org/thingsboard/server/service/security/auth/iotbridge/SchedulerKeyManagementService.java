// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
package org.thingsboard.server.service.security.auth.iotbridge;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.pat.ApiKey;
import org.thingsboard.server.common.data.pat.ApiKeyInfo;
import org.thingsboard.server.dao.pat.ApiKeyService;
import org.thingsboard.server.dao.sso.SsoAccountDao;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 批量管理各项目调度机器账号（svc-scheduler）的 API 密钥，供排水平台定时任务做设备反控。
 * <p>
 * 调用方信任锚与 {@link IoTBridgeController} 相同：排水平台私钥签名的 assertion（见
 * {@link IoTAssertionVerifier}），本服务不另行鉴权。每个项目租户下固定一个机器账号，
 * 其 API 密钥的创建策略为“幂等确保”：存在有效密钥则复用并返回，否则轮换铸造新密钥。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class SchedulerKeyManagementService {

    /** 未显式传入过期时间时的默认有效期：365 天 */
    private static final long DEFAULT_KEY_TTL_MS = 365L * 24 * 60 * 60 * 1000;

    private final IoTProvisionService provisionService;
    private final ApiKeyService apiKeyService;
    private final SsoAccountDao ssoAccountDao;

    /**
     * 确保项目存在有效的调度密钥：有效则复用；失效/禁用/不存在则删除旧密钥并铸造新密钥。
     * 项目租户尚未开通时报 unknown_project，不代为建租户，避免误操作产生垃圾租户。
     */
    public Map<String, Object> createKey(String projectId, String projectName, Long expirationTime)
            throws org.thingsboard.server.common.data.exception.ThingsboardException {
        UUID tenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
        if (tenantId == null) {
            return error(projectId, "unknown_project: project tenant is not provisioned yet");
        }
        IoTProvisionService.ProvisionResult provision = provisionService.ensureSchedulerAccount(projectId, projectName);
        User user = provision.user();
        TenantId tid = user.getTenantId();
        List<ApiKey> existingKeys = apiKeyService.findApiKeysByUserId(tid, user.getId());

        ApiKey validKey = existingKeys.stream()
                .filter(k -> k.isEnabled() && !k.isExpired())
                .findFirst()
                .orElse(null);
        if (validKey != null) {
            return result(projectId, Map.ofEntries(
                    Map.entry("loginName", user.getEmail()),
                    Map.entry("value", validKey.getValue()),
                    Map.entry("expirationTime", validKey.getExpirationTime()),
                    Map.entry("reused", true)));
        }

        // 旧密钥已失效：全部清除后铸造新密钥，保证账号名下始终只有一把有效密钥
        existingKeys.forEach(k -> apiKeyService.deleteApiKey(tid, k, true));
        ApiKeyInfo info = new ApiKeyInfo();
        info.setTenantId(tid);
        info.setUserId(user.getId());
        info.setEnabled(true);
        info.setDescription("Scheduler key for project " + projectId);
        long exp = expirationTime != null && expirationTime > 0
                ? expirationTime
                : System.currentTimeMillis() + DEFAULT_KEY_TTL_MS;
        info.setExpirationTime(exp);
        ApiKey saved = apiKeyService.saveApiKey(tid, info);
        log.info("[SchedulerKey] Minted API key for project [{}] account [{}], expires at {}",
                projectId, user.getEmail(), exp);
        return result(projectId, Map.ofEntries(
                Map.entry("loginName", user.getEmail()),
                Map.entry("value", saved.getValue()),
                Map.entry("expirationTime", exp),
                Map.entry("reused", false)));
    }

    /** 校验各项目调度密钥的存在与有效性，不返回密钥值。 */
    public Map<String, Object> checkKey(String projectId) {
        UUID tenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
        if (tenantId == null) {
            return result(projectId, Map.of("tenantExists", false, "accountExists", false, "keyCount", 0));
        }
        UUID userId = ssoAccountDao.findUserId(IoTProvisionService.SCHEDULER_WATER_USER_ID, projectId);
        if (userId == null) {
            return result(projectId, Map.of("tenantExists", true, "accountExists", false, "keyCount", 0));
        }
        List<ApiKey> keys = apiKeyService.findApiKeysByUserId(new TenantId(tenantId), new UserId(userId));
        ApiKey validKey = keys.stream()
                .filter(k -> k.isEnabled() && !k.isExpired())
                .findFirst()
                .orElse(null);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("tenantExists", true);
        data.put("accountExists", true);
        data.put("keyCount", keys.size());
        data.put("hasValidKey", validKey != null);
        data.put("enabled", validKey != null || keys.stream().anyMatch(ApiKey::isEnabled));
        if (validKey != null) {
            data.put("expired", false);
            data.put("expirationTime", validKey.getExpirationTime());
        }
        return result(projectId, data);
    }

    /** 批量获取项目调度密钥的元数据；includeValue=true 时附带密钥值（高风险，仅用于密钥找回）。 */
    public Map<String, Object> getKeys(String projectId, boolean includeValue) {
        UUID tenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
        if (tenantId == null) {
            return error(projectId, "unknown_project: project tenant is not provisioned yet");
        }
        UUID userId = ssoAccountDao.findUserId(IoTProvisionService.SCHEDULER_WATER_USER_ID, projectId);
        if (userId == null) {
            return result(projectId, Map.of("keys", List.of()));
        }
        List<ApiKey> keys = apiKeyService.findApiKeysByUserId(new TenantId(tenantId), new UserId(userId));
        List<Map<String, Object>> keyMetas = new ArrayList<>();
        for (ApiKey key : keys) {
            Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("enabled", key.isEnabled());
            meta.put("expired", key.isExpired());
            meta.put("expirationTime", key.getExpirationTime());
            meta.put("description", key.getDescription());
            if (includeValue) {
                meta.put("value", key.getValue());
            }
            keyMetas.add(meta);
        }
        return result(projectId, Map.of("keys", keyMetas));
    }

    /** 删除项目调度账号名下的全部 API 密钥（含缓存清理），用于下线或轮换。 */
    public Map<String, Object> deleteKeys(String projectId) {
        UUID tenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
        if (tenantId == null) {
            return error(projectId, "unknown_project: project tenant is not provisioned yet");
        }
        UUID userId = ssoAccountDao.findUserId(IoTProvisionService.SCHEDULER_WATER_USER_ID, projectId);
        if (userId == null) {
            return result(projectId, Map.of("deletedCount", 0));
        }
        List<ApiKey> keys = apiKeyService.findApiKeysByUserId(new TenantId(tenantId), new UserId(userId));
        if (!keys.isEmpty()) {
            apiKeyService.deleteByUserId(new TenantId(tenantId), new UserId(userId));
        }
        log.info("[SchedulerKey] Deleted {} API key(s) of scheduler account for project [{}]", keys.size(), projectId);
        return result(projectId, Map.of("deletedCount", keys.size()));
    }

    private static Map<String, Object> result(String projectId, Map<String, Object> data) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("status", "OK");
        out.putAll(data);
        return out;
    }

    private static Map<String, Object> error(String projectId, String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("status", "ERROR");
        out.put("error", message);
        return out;
    }

}
