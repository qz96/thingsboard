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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Sl651TraceBufferTest {

    private static byte[] frameWithPassword(int password) {
        byte[] raw = new byte[12];
        raw[8] = (byte) (password >> 8);
        raw[9] = (byte) password;
        return raw;
    }

    @Test
    void disabledBufferRecordsNothing() {
        Sl651TraceBuffer buffer = new Sl651TraceBuffer(false, 10, 10, 1_000_000, 60_000, 1.0);
        buffer.record("station", "UL", 0x31, 1, frameWithPassword(0x1234), "unmatched");
        assertTrue(buffer.snapshot("station").isEmpty());
        assertEquals(0, buffer.getTotalEntries());
    }

    @Test
    void zeroSampleRateRecordsNothing() {
        Sl651TraceBuffer buffer = new Sl651TraceBuffer(true, 10, 10, 1_000_000, 60_000, 0);
        buffer.record("station", "UL", 0x31, 1, frameWithPassword(0x1234), "unmatched");
        assertTrue(buffer.snapshot("station").isEmpty());
    }

    @Test
    void perStationCapKeepsNewestFrames() {
        Sl651TraceBuffer buffer = new Sl651TraceBuffer(true, 100, 3, 1_000_000, 0, 1.0);
        for (int serial = 1; serial <= 5; serial++) {
            buffer.record("station", "UL", 0x31, serial, frameWithPassword(0x1234), "unmatched");
        }
        List<Sl651TraceBuffer.Entry> entries = buffer.snapshot("station");
        assertEquals(3, entries.size());
        assertEquals(3, entries.get(0).getSerialNumber());
        assertEquals(5, entries.get(2).getSerialNumber());
        assertEquals(2, buffer.getDroppedCount());
    }

    @Test
    void totalCapDropsWhenFull() {
        Sl651TraceBuffer buffer = new Sl651TraceBuffer(true, 2, 10, 1_000_000, 0, 1.0);
        buffer.record("a", "UL", 0x31, 1, frameWithPassword(0x1111), "unmatched");
        buffer.record("b", "UL", 0x31, 2, frameWithPassword(0x2222), "unmatched");
        buffer.record("c", "UL", 0x31, 3, frameWithPassword(0x3333), "unmatched");
        assertEquals(2, buffer.getTotalEntries());
        assertEquals(1, buffer.getDroppedCount());
        assertTrue(buffer.snapshot("c").isEmpty());
    }

    @Test
    void expiredEntriesArePruned() throws InterruptedException {
        Sl651TraceBuffer buffer = new Sl651TraceBuffer(true, 100, 10, 1_000_000, 20, 1.0);
        buffer.record("station", "UL", 0x31, 1, frameWithPassword(0x1234), "unmatched");
        Thread.sleep(60);
        buffer.record("station", "UL", 0x31, 2, frameWithPassword(0x5678), "unmatched");
        List<Sl651TraceBuffer.Entry> entries = buffer.snapshot("station");
        assertEquals(1, entries.size());
        assertEquals(2, entries.get(0).getSerialNumber());
    }

    @Test
    void passwordBytesAreMasked() {
        Sl651TraceBuffer buffer = new Sl651TraceBuffer(true, 10, 10, 1_000_000, 60_000, 1.0);
        buffer.record("station", "DL", 0x49, 7, frameWithPassword(0x1234), "rpc:changePassword");
        String hex = buffer.snapshot("station").get(0).getHex();
        assertEquals("2A2A", hex.substring(16, 20));
        assertFalse(hex.contains("1234"));
        assertTrue(hex.length() == 24);
    }
}
