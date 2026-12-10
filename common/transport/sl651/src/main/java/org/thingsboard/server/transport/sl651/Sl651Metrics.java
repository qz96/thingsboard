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

import org.thingsboard.server.common.stats.StatsCounter;
import org.thingsboard.server.common.stats.StatsFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.concurrent.atomic.LongAdder;

/**
 * SL651 协议指标。
 *
 * 设计约束（对应加固计划 10.1）：
 * - 计数器名称固定、不按站码打标签，避免基数爆炸；
 * - 延迟与 pending 用聚合直方图，不维护每站延迟；
 * - 异常站只保留有界 top-N 候选（超出上限不再新增站点），用于定位问题。
 */
public class Sl651Metrics {

    public static final String AUTH_SUCCESS = "auth.success";
    public static final String AUTH_FAIL = "auth.fail";
    public static final String PASSWORD_FAIL = "password.fail";
    public static final String LEGACY_AUTH = "legacy.auth.count";
    public static final String SESSION_CONFLICT = "session.conflict";
    public static final String MATCH_SERIAL = "match.serial";
    public static final String MATCH_FUNCTION = "match.function-code";
    public static final String MATCH_WINDOW = "match.window";
    public static final String WINDOW_NO_TIME = "match.window.rejected.no_time";
    public static final String UNMATCHED_FRAMES = "unmatched.frames";
    public static final String RETRY_COUNT = "retry.count";
    public static final String RETRY_SUPPRESSED = "retry.suppressed";
    public static final String REPLAY_BLOCKED = "replay.blocked";

    private static final String[] COUNTER_NAMES = {
            AUTH_SUCCESS, AUTH_FAIL, PASSWORD_FAIL, LEGACY_AUTH, SESSION_CONFLICT,
            MATCH_SERIAL, MATCH_FUNCTION, MATCH_WINDOW, WINDOW_NO_TIME,
            UNMATCHED_FRAMES, RETRY_COUNT, RETRY_SUPPRESSED, REPLAY_BLOCKED
    };

    /** RPC 响应延迟直方图分桶（毫秒），最后一桶为 > 最大边界。 */
    private static final long[] LATENCY_BUCKETS_MS = {100, 250, 500, 1000, 2000, 5000, 10000, 30000};
    /** 异常站 top-N 候选上限，控制标签基数。 */
    private static final int MAX_TRACKED_STATIONS = 128;

    private final ConcurrentMap<String, AtomicLong> counters = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, StatsCounter> tbCounters = new ConcurrentHashMap<>();
    private final AtomicInteger rpcPending = new AtomicInteger();
    private final AtomicLongArray latencyBuckets = new AtomicLongArray(LATENCY_BUCKETS_MS.length + 1);
    private final LongAdder latencyCount = new LongAdder();
    private final LongAdder latencySumMs = new LongAdder();
    private final ConcurrentMap<String, StationAnomalies> stations = new ConcurrentHashMap<>();

    public Sl651Metrics(StatsFactory statsFactory) {
        for (String name : COUNTER_NAMES) {
            counters.put(name, new AtomicLong());
            if (statsFactory != null) {
                tbCounters.put(name, statsFactory.createStatsCounter("sl651", name));
            }
        }
        if (statsFactory != null) {
            statsFactory.createGauge("sl651", "rpc.pending", rpcPending);
        }
    }

    public void increment(String name) {
        AtomicLong counter = counters.get(name);
        if (counter != null) {
            counter.incrementAndGet();
        }
        StatsCounter tbCounter = tbCounters.get(name);
        if (tbCounter != null) {
            tbCounter.increment();
        }
    }

    public long get(String name) {
        AtomicLong counter = counters.get(name);
        return counter == null ? 0 : counter.get();
    }

    public void setRpcPending(int pending) {
        rpcPending.set(Math.max(0, pending));
    }

    public int getRpcPending() {
        return rpcPending.get();
    }

    /**
     * 记录一次 RPC 响应延迟（下发到应答/超时）。
     */
    public void recordRpcLatency(long elapsedMs) {
        long value = Math.max(0, elapsedMs);
        latencyCount.increment();
        latencySumMs.add(value);
        int bucket = 0;
        while (bucket < LATENCY_BUCKETS_MS.length && value > LATENCY_BUCKETS_MS[bucket]) {
            bucket++;
        }
        latencyBuckets.incrementAndGet(bucket);
    }

    public HistogramSnapshot getLatencySnapshot() {
        long[] bucketCounts = new long[LATENCY_BUCKETS_MS.length + 1];
        for (int i = 0; i < bucketCounts.length; i++) {
            bucketCounts[i] = latencyBuckets.get(i);
        }
        long count = latencyCount.sum();
        long total = latencySumMs.sum();
        return new HistogramSnapshot(count, total, count == 0 ? 0 : (double) total / count,
                LATENCY_BUCKETS_MS.clone(), bucketCounts);
    }

    /**
     * 记录异常站（未匹配帧 / 超时重试），仅保留有界候选集。
     */
    public void onStationAnomaly(String station, boolean retry) {
        if (station == null || station.isEmpty()) {
            return;
        }
        StationAnomalies anomalies = stations.get(station);
        if (anomalies == null) {
            if (stations.size() >= MAX_TRACKED_STATIONS) {
                return;
            }
            anomalies = stations.computeIfAbsent(station, k -> new StationAnomalies());
        }
        if (retry) {
            anomalies.retries.incrementAndGet();
        } else {
            anomalies.unmatched.incrementAndGet();
        }
    }

    /**
     * 按异常总数（未匹配 + 超时）降序返回 top-N 站点。
     */
    public List<StationStat> topStations(int n) {
        return stations.entrySet().stream()
                .map(e -> new StationStat(e.getKey(),
                        e.getValue().unmatched.get(), e.getValue().retries.get()))
                .sorted(Comparator.comparingLong((StationStat s) -> s.getUnmatched() + s.getRetries()).reversed())
                .limit(Math.max(0, n))
                .collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
    }

    public static final class HistogramSnapshot {
        private final long count;
        private final long sumMs;
        private final double avgMs;
        private final long[] bucketBoundsMs;
        private final long[] bucketCounts;

        private HistogramSnapshot(long count, long sumMs, double avgMs,
                                  long[] bucketBoundsMs, long[] bucketCounts) {
            this.count = count;
            this.sumMs = sumMs;
            this.avgMs = avgMs;
            this.bucketBoundsMs = bucketBoundsMs;
            this.bucketCounts = bucketCounts;
        }

        public long getCount() {
            return count;
        }

        public long getSumMs() {
            return sumMs;
        }

        public double getAvgMs() {
            return avgMs;
        }

        public long[] getBucketBoundsMs() {
            return bucketBoundsMs;
        }

        public long[] getBucketCounts() {
            return bucketCounts;
        }
    }

    public static final class StationStat {
        private final String station;
        private final long unmatched;
        private final long retries;

        private StationStat(String station, long unmatched, long retries) {
            this.station = station;
            this.unmatched = unmatched;
            this.retries = retries;
        }

        public String getStation() {
            return station;
        }

        public long getUnmatched() {
            return unmatched;
        }

        public long getRetries() {
            return retries;
        }
    }

    private static final class StationAnomalies {
        private final AtomicLong unmatched = new AtomicLong();
        private final AtomicLong retries = new AtomicLong();
    }
}
