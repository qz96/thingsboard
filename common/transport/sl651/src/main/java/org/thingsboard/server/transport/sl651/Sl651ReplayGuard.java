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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 控制类命令（改密 0x49、校时 0x4A 等）的重放防护。
 *
 * 指纹 = 站码 + 功能码 + 载荷哈希；同一 requestId 视为 core 对同一 RPC 的重试直接放行，
 * 不同 requestId 在 TTL 窗口内命中同一指纹视为重复执行，拒绝下发并告警。
 * 缓存有容量上限，避免伪造命令导致内存膨胀。
 */
public class Sl651ReplayGuard {

    private static final int DEFAULT_MAX_ENTRIES = 4096;

    private final long ttlMs;
    private final int maxEntries;
    private final ConcurrentMap<String, Record> records = new ConcurrentHashMap<>();

    public Sl651ReplayGuard(long ttlMs) {
        this(ttlMs, DEFAULT_MAX_ENTRIES);
    }

    Sl651ReplayGuard(long ttlMs, int maxEntries) {
        this.ttlMs = Math.max(0, ttlMs);
        this.maxEntries = Math.max(1, maxEntries);
    }

    /**
     * 记录并判定该命令是否允许下发。
     *
     * @return true=允许下发；false=窗口内重复（重放），应拒绝
     */
    public boolean allow(String fingerprint, int requestId) {
        if (ttlMs <= 0) {
            return true;
        }
        long now = System.currentTimeMillis();
        while (true) {
            Record existing = records.get(fingerprint);
            if (existing != null && existing.expireAt > now) {
                return existing.requestId == requestId;
            }
            Record fresh = new Record(requestId, now + ttlMs);
            boolean stored = existing == null
                    ? records.putIfAbsent(fingerprint, fresh) == null
                    : records.replace(fingerprint, existing, fresh);
            if (stored) {
                evictIfNeeded(now);
                return true;
            }
        }
    }

    /**
     * 命令指纹：站码 + 功能码 + 载荷 SHA-256。
     */
    public static String fingerprint(String stationCode, int functionCode, String payload) {
        return (stationCode == null ? "" : stationCode) + '|' + functionCode + '|' + sha256(payload);
    }

    private static String sha256(String payload) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] value = payload == null ? new byte[0] : payload.getBytes(StandardCharsets.UTF_8);
            byte[] hash = digest.digest(value);
            char[] hex = new char[hash.length * 2];
            final char[] digits = "0123456789abcdef".toCharArray();
            for (int i = 0; i < hash.length; i++) {
                int b = hash[i] & 0xFF;
                hex[i * 2] = digits[b >>> 4];
                hex[i * 2 + 1] = digits[b & 0x0F];
            }
            return new String(hex);
        } catch (Exception e) {
            // SHA-256 一定存在；兜底避免因环境异常导致 RPC 全被拒绝
            return Integer.toHexString(String.valueOf(payload).hashCode());
        }
    }

    private void evictIfNeeded(long now) {
        if (records.size() <= maxEntries) {
            return;
        }
        records.entrySet().removeIf(entry -> entry.getValue().expireAt <= now);
        int overflow = records.size() - maxEntries;
        if (overflow <= 0) {
            return;
        }
        for (String key : records.keySet()) {
            if (overflow-- <= 0) {
                break;
            }
            records.remove(key);
        }
    }

    private static final class Record {
        private final int requestId;
        private final long expireAt;

        private Record(int requestId, long expireAt) {
            this.requestId = requestId;
            this.expireAt = expireAt;
        }
    }
}
