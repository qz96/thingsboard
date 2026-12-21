/*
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
package org.thingsboard.server.service.sl651;

import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.StringUtils;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.exception.DataValidationException;
import org.thingsboard.server.service.entitiy.device.TbDeviceService;
import org.thingsboard.server.transport.sl651.Sl651PasswordHasher;
import org.thingsboard.server.transport.sl651.Sl651StationInfo;
import org.thingsboard.server.transport.sl651.Sl651StationService;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * SL651 站码管理：原子创建 TB 设备与 sl651_station 映射。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Sl651StationAdminService {

    private static final String INSERT_SQL = """
            INSERT INTO sl651_station
                (station_code, tenant_id, device_id, gateway_device_id,
                 password_hmac, previous_password_hmac, password_state, password_rotated_time,
                 ip_allowlist, echo_capable, enabled, version, created_time, updated_time)
            VALUES (?, ?, ?, ?, ?, NULL, ?, NULL, ?, 0, true, 0, ?, ?)
            """;

    private final TbDeviceService tbDeviceService;
    private final JdbcTemplate jdbcTemplate;
    private final Sl651StationService stationService;

    @Value("${transport.sl651.auth.password.pepper:}")
    private String passwordPepper;

    @Transactional
    public Device createStation(CreateStationRequest request, User user) throws Exception {
        String stationCode = normalizeStationCode(request.getStationCode());
        if (request.getTenantId() == null) {
            throw new DataValidationException("tenantId 不能为空");
        }
        if (request.getPassword() != null
                && (request.getPassword() < 0 || request.getPassword() > 0xFFFF)) {
            throw new DataValidationException("password 必须是 0~65535 的整数");
        }
        Long existing = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM sl651_station WHERE station_code = ?",
                Long.class, stationCode);
        if (existing != null && existing > 0) {
            throw new DataValidationException("站码已存在: " + stationCode);
        }

        Device device = new Device();
        device.setTenantId(new TenantId(request.getTenantId()));
        device.setName(StringUtils.isBlank(request.getDeviceName())
                ? "SL651-" + stationCode : request.getDeviceName().trim());
        device.setType("SL651");
        Device saved = tbDeviceService.save(device, request.getAccessToken(), user);

        String passwordHmac = request.getPassword() == null
                ? null : Sl651PasswordHasher.hash(passwordPepper, request.getPassword());
        String passwordState = passwordHmac == null
                ? Sl651StationInfo.STATE_PENDING : Sl651StationInfo.STATE_ACTIVE;
        long now = System.currentTimeMillis();
        try {
            jdbcTemplate.update(INSERT_SQL,
                    stationCode,
                    request.getTenantId(),
                    saved.getId().getId(),
                    request.getGatewayDeviceId(),
                    passwordHmac,
                    passwordState,
                    trimToNull(request.getIpAllowlist()),
                    now,
                    now);
        } catch (DataIntegrityViolationException e) {
            throw new DataValidationException("站码或设备已存在: " + stationCode);
        }
        log.info("创建 SL651 站码映射: station={}, deviceId={}, state={}",
                stationCode, saved.getId(), passwordState);
        return saved;
    }

    /**
     * 发起密码轮换：旧密码保留在 previous_password_hmac，状态置 ROTATING。
     */
    @Transactional
    public void rotatePassword(String stationCode, Integer newPassword) {
        String code = normalizeStationCode(stationCode);
        checkPassword(newPassword);
        long now = System.currentTimeMillis();
        int updated = jdbcTemplate.update("""
                UPDATE sl651_station
                   SET previous_password_hmac = password_hmac,
                       password_hmac = ?,
                       password_state = ?,
                       password_rotated_time = ?,
                       version = version + 1,
                       updated_time = ?
                 WHERE station_code = ?
                """, Sl651PasswordHasher.hash(passwordPepper, newPassword),
                Sl651StationInfo.STATE_ROTATING, now, now, code);
        if (updated == 0) {
            throw new DataValidationException("站码不存在: " + code);
        }
        stationService.invalidate(code);
        log.info("发起 SL651 密码轮换: station={}", code);
    }

    /**
     * 确认密码轮换完成：清除旧密码，状态置 ACTIVE。
     */
    @Transactional
    public void confirmPassword(String stationCode) {
        String code = normalizeStationCode(stationCode);
        long now = System.currentTimeMillis();
        int updated = jdbcTemplate.update("""
                UPDATE sl651_station
                   SET password_state = ?,
                       previous_password_hmac = NULL,
                       version = version + 1,
                       updated_time = ?
                 WHERE station_code = ?
                """, Sl651StationInfo.STATE_ACTIVE, now, code);
        if (updated == 0) {
            throw new DataValidationException("站码不存在: " + code);
        }
        stationService.invalidate(code);
        log.info("确认 SL651 密码轮换: station={}", code);
    }

    private void checkPassword(Integer password) {
        if (password == null || password < 0 || password > 0xFFFF) {
            throw new DataValidationException("password 必须是 0~65535 的整数");
        }
    }

    public List<StationView> listStations(UUID tenantId, String search) {
        String sql = """
                SELECT s.station_code, s.tenant_id, s.device_id, d.name AS device_name,
                       s.password_state, s.ip_allowlist, s.echo_capable, s.enabled,
                       s.created_time, s.updated_time
                  FROM sl651_station s
                  LEFT JOIN device d ON d.id = s.device_id
                 WHERE s.tenant_id = ?
                """;
        String keyword = search == null ? null : search.trim().toLowerCase(Locale.ROOT);
        boolean hasKeyword = keyword != null && !keyword.isEmpty();
        if (hasKeyword) {
            sql += " AND (LOWER(s.station_code) LIKE ? OR LOWER(d.name) LIKE ?)";
        }
        sql += " ORDER BY s.station_code";
        Object[] args = hasKeyword
                ? new Object[]{tenantId, "%" + keyword + "%", "%" + keyword + "%"}
                : new Object[]{tenantId};
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            StationView view = new StationView();
            view.setStationCode(rs.getString("station_code"));
            view.setTenantId(rs.getObject("tenant_id", UUID.class));
            view.setDeviceId(rs.getObject("device_id", UUID.class));
            view.setDeviceName(rs.getString("device_name"));
            view.setPasswordState(rs.getString("password_state"));
            view.setIpAllowlist(rs.getString("ip_allowlist"));
            view.setEchoCapable(rs.getInt("echo_capable"));
            view.setEnabled(rs.getBoolean("enabled"));
            view.setCreatedTime(rs.getLong("created_time"));
            view.setUpdatedTime(rs.getLong("updated_time"));
            return view;
        }, args);
    }

    private String normalizeStationCode(String stationCode) {
        if (stationCode == null || stationCode.isBlank()) {
            throw new DataValidationException("stationCode 不能为空");
        }
        String value = stationCode.trim().toUpperCase(Locale.ROOT);
        if (!value.matches("[0-9A-F]{10}")) {
            throw new DataValidationException("stationCode 必须是 10 位十六进制站码");
        }
        return value;
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @Data
    public static class CreateStationRequest {
        private String stationCode;
        private UUID tenantId;
        private String deviceName;
        private String accessToken;
        private Integer password;
        private String ipAllowlist;
        private UUID gatewayDeviceId;
    }

    @Data
    public static class StationView {
        private String stationCode;
        private UUID tenantId;
        private UUID deviceId;
        private String deviceName;
        private String passwordState;
        private String ipAllowlist;
        private int echoCapable;
        private boolean enabled;
        private long createdTime;
        private long updatedTime;
    }
}
