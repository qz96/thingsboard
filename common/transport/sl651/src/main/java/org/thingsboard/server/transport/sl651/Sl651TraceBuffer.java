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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * SL651 协议追踪：按站码维护最近若干帧原始报文（密码字段脱敏），用于定位
 * 「未匹配 / 窗口匹配 / 超时」问题。
 *
 * 受限于总帧数、单站帧数、总内存（按 hex 文本长度近似）与保留时长；
 * 采样率默认较低，关闭时不产生任何开销。超限丢弃计入 {@link #getDroppedCount()}。
 */
@Slf4j
public class Sl651TraceBuffer {

    /** 标准帧头中密码字段起始偏移：起始符2 + 中心站1 + 遥测站5（上下行均为该位置） */
    private static final int PASSWORD_OFFSET = 8;
    private static final int ENTRY_OVERHEAD_BYTES = 96;
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    private final boolean enabled;
    private final double sampleRate;
    private final int maxEntries;
    private final int maxPerStation;
    private final long maxBytes;
    private final long retentionMs;

    private final ConcurrentMap<String, Deque<Entry>> stations = new ConcurrentHashMap<>();
    private final AtomicInteger totalEntries = new AtomicInteger();
    private final AtomicLong totalBytes = new AtomicLong();
    private final AtomicLong dropped = new AtomicLong();

    public Sl651TraceBuffer(boolean enabled, int maxEntries, int maxPerStation,
                            long maxBytes, long retentionMs, double sampleRate) {
        this.enabled = enabled;
        this.maxEntries = Math.max(1, maxEntries);
        this.maxPerStation = Math.max(1, maxPerStation);
        this.maxBytes = Math.max(1024, maxBytes);
        this.retentionMs = Math.max(0, retentionMs);
        this.sampleRate = Math.max(0, Math.min(1, sampleRate));
    }

    public boolean isEnabled() {
        return enabled;
    }

    /**
     * 记录一帧原始报文（自动脱敏密码字段）。
     *
     * @param matchResult 匹配结果，例如 serial / function-code / window / unmatched / invalid
     */
    public void record(String station, String direction, int functionCode, int serialNumber,
                       byte[] rawFrame, String matchResult) {
        if (!enabled || rawFrame == null || rawFrame.length == 0) {
            return;
        }
        if (sampleRate <= 0 || (sampleRate < 1 && ThreadLocalRandom.current().nextDouble() >= sampleRate)) {
            return;
        }
        String hex = toMaskedHex(rawFrame);
        long size = hex.length() + ENTRY_OVERHEAD_BYTES;
        long now = System.currentTimeMillis();
        String key = station == null ? "" : station;

        // 先做全局容量检查（逐站加锁，避免跨站锁嵌套导致死锁）
        if (totalEntries.get() >= maxEntries || totalBytes.get() + size > maxBytes) {
            if (pruneGlobal(now) == 0
                    || totalEntries.get() >= maxEntries
                    || totalBytes.get() + size > maxBytes) {
                dropped.incrementAndGet();
                log.debug("[{}] 协议追踪超限丢弃: trace.dropped={}", key, dropped.get());
                return;
            }
        }

        Deque<Entry> deque = stations.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            pruneExpired(deque, now);
            while (deque.size() >= maxPerStation) {
                removeOldest(deque);
                dropped.incrementAndGet();
            }
            deque.addLast(new Entry(now, key, direction, functionCode, serialNumber, hex, matchResult));
            totalEntries.incrementAndGet();
            totalBytes.addAndGet(size);
        }
    }

    /**
     * 导出某站最近帧（已脱敏）。
     */
    public List<Entry> snapshot(String station) {
        Deque<Entry> deque = stations.get(station == null ? "" : station);
        if (deque == null) {
            return List.of();
        }
        synchronized (deque) {
            return new ArrayList<>(deque);
        }
    }

    public int getTotalEntries() {
        return totalEntries.get();
    }

    public long getDroppedCount() {
        return dropped.get();
    }

    private void pruneExpired(Deque<Entry> deque, long now) {
        if (retentionMs <= 0) {
            return;
        }
        while (!deque.isEmpty() && now - deque.peekFirst().timestamp > retentionMs) {
            removeOldest(deque);
        }
    }

    /**
     * 全局清理过期条目，返回清理数量。
     */
    private int pruneGlobal(long now) {
        int removed = 0;
        for (Deque<Entry> deque : stations.values()) {
            synchronized (deque) {
                int before = deque.size();
                pruneExpired(deque, now);
                removed += before - deque.size();
            }
        }
        return removed;
    }

    private void removeOldest(Deque<Entry> deque) {
        Entry removed = deque.pollFirst();
        if (removed != null) {
            totalEntries.decrementAndGet();
            totalBytes.addAndGet(-(removed.hex.length() + ENTRY_OVERHEAD_BYTES));
        }
    }

    private static String toMaskedHex(byte[] raw) {
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (int i = 0; i < raw.length; i++) {
            if (i == PASSWORD_OFFSET || i == PASSWORD_OFFSET + 1) {
                sb.append("2A");
            } else {
                int b = raw[i] & 0xFF;
                sb.append(HEX[b >>> 4]).append(HEX[b & 0x0F]);
            }
        }
        return sb.toString();
    }

    /**
     * 单帧追踪记录（hex 已脱敏）。
     */
    public static final class Entry {
        private final long timestamp;
        private final String station;
        private final String direction;
        private final int functionCode;
        private final int serialNumber;
        private final String hex;
        private final String matchResult;

        private Entry(long timestamp, String station, String direction, int functionCode,
                      int serialNumber, String hex, String matchResult) {
            this.timestamp = timestamp;
            this.station = station;
            this.direction = direction;
            this.functionCode = functionCode;
            this.serialNumber = serialNumber;
            this.hex = hex;
            this.matchResult = matchResult;
        }

        public long getTimestamp() {
            return timestamp;
        }

        public String getStation() {
            return station;
        }

        public String getDirection() {
            return direction;
        }

        public int getFunctionCode() {
            return functionCode;
        }

        public int getSerialNumber() {
            return serialNumber;
        }

        public String getHex() {
            return hex;
        }

        public String getMatchResult() {
            return matchResult;
        }
    }
}
