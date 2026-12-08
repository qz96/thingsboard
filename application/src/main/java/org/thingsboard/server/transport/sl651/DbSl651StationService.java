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
package org.thingsboard.server.transport.sl651;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * sl651_station 的数据库实现（单体内嵌模式）。
 *
 * 查询会 join device_credentials 取得 TB ACCESS_TOKEN，供传输层完成二次校验。
 * 该实现允许阻塞，调用方必须在 transport executor 中执行。
 */
@Slf4j
@Component
public class DbSl651StationService implements Sl651StationService {

    private static final String SELECT_SQL = """
            SELECT s.station_code, s.tenant_id, s.device_id, s.gateway_device_id,
                   s.password_hmac, s.previous_password_hmac, s.password_state,
                   s.password_rotated_time, s.ip_allowlist, s.echo_capable,
                   s.enabled, s.version,
                   dc.credentials_id AS access_token
            FROM sl651_station s
            LEFT JOIN device_credentials dc
                   ON dc.device_id = s.device_id
                  AND dc.credentials_type = 'ACCESS_TOKEN'
            WHERE s.station_code = ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final long cacheTtlMs;
    private final long negativeTtlMs;
    private final ConcurrentMap<String, CachedStation> cache = new ConcurrentHashMap<>();
    private volatile long tableUnavailableUntil;

    @Autowired
    public DbSl651StationService(JdbcTemplate jdbcTemplate,
                                 @Value("${transport.sl651.mapping.cache_ttl_seconds:60}") long cacheTtlSeconds,
                                 @Value("${transport.sl651.mapping.negative_cache_ttl_seconds:5}") long negativeTtlSeconds) {
        this.jdbcTemplate = jdbcTemplate;
        this.cacheTtlMs = Math.max(5, cacheTtlSeconds) * 1000L;
        this.negativeTtlMs = Math.max(1, negativeTtlSeconds) * 1000L;
    }

    @Override
    public Sl651StationInfo findStation(String stationCode) {
        if (stationCode == null || stationCode.isBlank()) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now < tableUnavailableUntil) {
            return null;
        }
        String key = stationCode.trim().toUpperCase(Locale.ROOT);
        CachedStation cached = cache.get(key);
        if (cached != null) {
            long ttl = cached.info == null ? negativeTtlMs : cacheTtlMs;
            if (now - cached.loadedAt < ttl) {
                return cached.info;
            }
        }
        Sl651StationInfo info = load(key);
        cache.put(key, new CachedStation(info, now));
        return info;
    }

    @Override
    public void invalidate(String stationCode) {
        if (stationCode != null) {
            cache.remove(stationCode.trim().toUpperCase(Locale.ROOT));
        }
    }

    @Override
    public void confirmPasswordRotation(String stationCode) {
        if (stationCode == null) {
            return;
        }
        String key = stationCode.trim().toUpperCase(Locale.ROOT);
        try {
            long now = System.currentTimeMillis();
            int updated = jdbcTemplate.update("""
                    UPDATE sl651_station
                       SET password_state = 'ACTIVE',
                           previous_password_hmac = NULL,
                           version = version + 1,
                           updated_time = ?
                     WHERE station_code = ?
                       AND password_state = 'ROTATING'
                    """, now, key);
            if (updated > 0) {
                log.info("SL651 0x49 改密成功，自动确认轮换: station={}", key);
            }
        } catch (DataAccessException e) {
            log.error("自动确认 SL651 密码轮换失败: station={}", key, e);
        } finally {
            invalidate(key);
        }
    }

    @Override
    public boolean isAvailable() {
        return System.currentTimeMillis() >= tableUnavailableUntil;
    }

    private Sl651StationInfo load(String stationCode) {
        try {
            List<Sl651StationInfo> rows = jdbcTemplate.query(SELECT_SQL,
                    ps -> ps.setString(1, stationCode),
                    (rs, rowNum) -> mapRow(rs));
            return rows.isEmpty() ? null : rows.get(0);
        } catch (DataAccessException e) {
            String message = String.valueOf(e.getMessage());
            if (message.contains("does not exist") || message.contains("不存在")
                    || message.contains("relation") || message.contains("undefined table")) {
                tableUnavailableUntil = System.currentTimeMillis() + 30_000L;
                log.warn("表 sl651_station 不存在，SL651 站码映射暂不可用；enforce 模式将拒绝连接（30 秒后重试）");
            } else {
                log.error("读取 SL651 站码映射失败（station={}）", stationCode, e);
            }
            return null;
        }
    }

    private Sl651StationInfo mapRow(ResultSet rs) throws SQLException {
        Sl651StationInfo info = new Sl651StationInfo();
        info.setStationCode(rs.getString("station_code"));
        info.setTenantId(uuid(rs, "tenant_id"));
        info.setDeviceId(uuid(rs, "device_id"));
        info.setGatewayDeviceId(uuid(rs, "gateway_device_id"));
        info.setPasswordHmac(rs.getString("password_hmac"));
        info.setPreviousPasswordHmac(rs.getString("previous_password_hmac"));
        info.setPasswordState(rs.getString("password_state"));
        long rotated = rs.getLong("password_rotated_time");
        info.setPasswordRotatedTime(rs.wasNull() ? null : rotated);
        info.setIpAllowlist(rs.getString("ip_allowlist"));
        info.setEchoCapable(rs.getInt("echo_capable"));
        info.setEnabled(rs.getBoolean("enabled"));
        info.setVersion(rs.getLong("version"));
        info.setAccessToken(rs.getString("access_token"));
        return info;
    }

    private UUID uuid(ResultSet rs, String column) throws SQLException {
        Object value = rs.getObject(column);
        if (value == null) {
            return null;
        }
        if (value instanceof UUID id) {
            return id;
        }
        return UUID.fromString(value.toString());
    }

    private static final class CachedStation {
        private final Sl651StationInfo info;
        private final long loadedAt;

        private CachedStation(Sl651StationInfo info, long loadedAt) {
            this.info = info;
            this.loadedAt = loadedAt;
        }
    }
}
