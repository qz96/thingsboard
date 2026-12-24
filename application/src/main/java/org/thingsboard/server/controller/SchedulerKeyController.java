// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
package org.thingsboard.server.controller;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.queue.util.TbCoreComponent;
import org.thingsboard.server.service.security.auth.iotbridge.IoTAssertionVerifier;
import org.thingsboard.server.service.security.auth.iotbridge.SchedulerKeyManagementService;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 排水平台定时任务的调度密钥批量管理接口（无人值守场景）。
 * <p>
 * 与 {@link IoTBridgeController} 共用同一条信任链：请求体中的 assertion 必须由排水平台私钥
 * 签名（RS256），平台侧校验签名、issuer、audience、有效期并一次性消费 jti。assertion 需携带
 * {@code projectIds} 声明（数组或逗号分隔字符串）以授权批量操作的项目清单。
 * <p>
 * 四个操作均为逐项目独立处理、部分成功属正常结果；密钥值仅在 create 与 get(含值) 时返回。
 */
@RestController
@TbCoreComponent
@RequestMapping("/api/noauth/iot/scheduler-keys")
@RequiredArgsConstructor
@Slf4j
public class SchedulerKeyController {

    private static final int MAX_BATCH_SIZE = 50;
    private static final int MAX_PROJECT_ID_LENGTH = 64;

    private final IoTAssertionVerifier assertionVerifier;
    private final SchedulerKeyManagementService keyManagementService;

    @PostMapping("/create")
    public ResponseEntity<?> create(@RequestBody SchedulerKeyRequest request) throws ThingsboardException {
        List<String> projectIds = extractProjectIds(request);
        Long expirationTime = request.getExpirationTime();
        if (expirationTime != null && expirationTime <= System.currentTimeMillis()) {
            throw new ThingsboardException("expirationTime must be in the future", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        List<Map<String, Object>> results = process(request, projectIds,
                projectId -> keyManagementService.createKey(projectId, request.getProjectName(), expirationTime));
        return ResponseEntity.ok(Map.of("results", results));
    }

    @PostMapping("/check")
    public ResponseEntity<?> check(@RequestBody SchedulerKeyRequest request) throws ThingsboardException {
        List<String> projectIds = extractProjectIds(request);
        List<Map<String, Object>> results = process(request, projectIds,
                keyManagementService::checkKey);
        return ResponseEntity.ok(Map.of("results", results));
    }

    @PostMapping("/get")
    public ResponseEntity<?> get(@RequestBody SchedulerKeyRequest request) throws ThingsboardException {
        List<String> projectIds = extractProjectIds(request);
        boolean includeValue = Boolean.TRUE.equals(request.getIncludeValue());
        List<Map<String, Object>> results = process(request, projectIds,
                projectId -> keyManagementService.getKeys(projectId, includeValue));
        return ResponseEntity.ok(Map.of("results", results));
    }

    @PostMapping("/delete")
    public ResponseEntity<?> delete(@RequestBody SchedulerKeyRequest request) throws ThingsboardException {
        List<String> projectIds = extractProjectIds(request);
        List<Map<String, Object>> results = process(request, projectIds,
                keyManagementService::deleteKeys);
        return ResponseEntity.ok(Map.of("results", results));
    }

    private List<Map<String, Object>> process(SchedulerKeyRequest request, List<String> projectIds,
                                              ProjectOperation operation) {
        List<Map<String, Object>> results = new ArrayList<>();
        for (String projectId : projectIds) {
            try {
                results.add(operation.execute(projectId));
            } catch (Exception e) {
                log.warn("[SchedulerKey] Operation failed for project [{}]: {}", projectId, e.getMessage());
                Map<String, Object> failed = new LinkedHashMap<>();
                failed.put("projectId", projectId);
                failed.put("status", "ERROR");
                failed.put("error", e.getMessage());
                results.add(failed);
            }
        }
        return results;
    }

    /** 校验 assertion 并提取授权的 projectIds 清单。 */
    private List<String> extractProjectIds(SchedulerKeyRequest request) throws ThingsboardException {
        if (request == null || request.getAssertion() == null) {
            throw new ThingsboardException("Missing assertion", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        Claims claims = assertionVerifier.verify(request.getAssertion());
        Object raw = claims.get("projectIds");
        List<String> projectIds = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    projectIds.add(String.valueOf(item).trim());
                }
            }
        } else if (raw instanceof String str && !str.isBlank()) {
            for (String part : str.split(",")) {
                if (!part.isBlank()) {
                    projectIds.add(part.trim());
                }
            }
        }
        if (projectIds.isEmpty()) {
            throw new ThingsboardException("Assertion projectIds is missing", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (projectIds.size() > MAX_BATCH_SIZE) {
            throw new ThingsboardException("projectIds exceeds batch limit " + MAX_BATCH_SIZE,
                    ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        for (String projectId : projectIds) {
            if (projectId.length() > MAX_PROJECT_ID_LENGTH) {
                throw new ThingsboardException("Invalid projectId length: " + projectId,
                        ThingsboardErrorCode.BAD_REQUEST_PARAMS);
            }
        }
        return projectIds.stream().distinct().toList();
    }

    @FunctionalInterface
    private interface ProjectOperation {
        Map<String, Object> execute(String projectId) throws Exception;
    }

    public static class SchedulerKeyRequest {
        private String assertion;
        /** create：密钥过期时间（epoch 毫秒），缺省为 365 天 */
        private Long expirationTime;
        /** get：是否附带密钥值，默认 false */
        private Boolean includeValue;
        /** create：可选的项目名称，用于机器账号展示信息 */
        private String projectName;

        public String getAssertion() {
            return assertion;
        }

        public void setAssertion(String assertion) {
            this.assertion = assertion;
        }

        public Long getExpirationTime() {
            return expirationTime;
        }

        public void setExpirationTime(Long expirationTime) {
            this.expirationTime = expirationTime;
        }

        public Boolean getIncludeValue() {
            return includeValue;
        }

        public void setIncludeValue(Boolean includeValue) {
            this.includeValue = includeValue;
        }

        public String getProjectName() {
            return projectName;
        }

        public void setProjectName(String projectName) {
            this.projectName = projectName;
        }
    }

}
