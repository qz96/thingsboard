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

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Sl651MetricsTest {

    @Test
    void countersAccumulate() {
        Sl651Metrics metrics = new Sl651Metrics(null);
        metrics.increment(Sl651Metrics.AUTH_SUCCESS);
        metrics.increment(Sl651Metrics.AUTH_SUCCESS);
        metrics.increment(Sl651Metrics.RETRY_COUNT);
        assertEquals(2, metrics.get(Sl651Metrics.AUTH_SUCCESS));
        assertEquals(1, metrics.get(Sl651Metrics.RETRY_COUNT));
        assertEquals(0, metrics.get(Sl651Metrics.AUTH_FAIL));
    }

    @Test
    void latencyHistogramBuckets() {
        Sl651Metrics metrics = new Sl651Metrics(null);
        metrics.recordRpcLatency(50);
        metrics.recordRpcLatency(300);
        metrics.recordRpcLatency(60_000);

        Sl651Metrics.HistogramSnapshot snapshot = metrics.getLatencySnapshot();
        assertEquals(3, snapshot.getCount());
        assertEquals(60_350, snapshot.getSumMs());
        long[] counts = snapshot.getBucketCounts();
        // 50ms → 第 1 桶(≤100)，300ms → 第 3 桶(≤500)，60s → 最后一桶
        assertEquals(1, counts[0]);
        assertEquals(1, counts[2]);
        assertEquals(1, counts[8]);
    }

    @Test
    void topStationsAreOrderedAndLimited() {
        Sl651Metrics metrics = new Sl651Metrics(null);
        metrics.onStationAnomaly("a", false);
        metrics.onStationAnomaly("b", true);
        metrics.onStationAnomaly("b", true);
        metrics.onStationAnomaly("c", false);
        metrics.onStationAnomaly("c", true);
        metrics.onStationAnomaly("c", false);

        List<Sl651Metrics.StationStat> top = metrics.topStations(2);
        assertEquals(2, top.size());
        assertEquals("c", top.get(0).getStation());
        assertEquals("b", top.get(1).getStation());
    }

    @Test
    void trackedStationCardinalityIsBounded() {
        Sl651Metrics metrics = new Sl651Metrics(null);
        for (int i = 0; i < 200; i++) {
            metrics.onStationAnomaly("station-" + i, false);
        }
        assertEquals(128, metrics.topStations(1000).size());
    }

    @Test
    void pendingGaugeTracksValue() {
        Sl651Metrics metrics = new Sl651Metrics(null);
        metrics.setRpcPending(5);
        assertEquals(5, metrics.getRpcPending());
        metrics.setRpcPending(-1);
        assertEquals(0, metrics.getRpcPending());
    }
}
