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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Sl651SecurityUtilsTest {

    @Test
    void passwordHashIsStableAndComparable() {
        String hash = Sl651PasswordHasher.hash("pepper", 0x1234);
        assertEquals(hash, Sl651PasswordHasher.hash("pepper", 0x1234));
        assertTrue(Sl651PasswordHasher.matches(hash, "pepper", 0x1234));
        assertFalse(Sl651PasswordHasher.matches(hash, "pepper", 0x1235));
        assertFalse(Sl651PasswordHasher.matches(hash, "other", 0x1234));
        assertFalse(Sl651PasswordHasher.matches(null, "pepper", 0x1234));
    }

    @Test
    void ipAllowlistSupportsExactCidrAndWildcard() {
        assertTrue(Sl651IpMatcher.matches(null, "10.0.0.1"));
        assertTrue(Sl651IpMatcher.matches("", "10.0.0.1"));
        assertTrue(Sl651IpMatcher.matches("*", "10.0.0.1"));
        assertTrue(Sl651IpMatcher.matches("10.0.0.1", "10.0.0.1"));
        assertFalse(Sl651IpMatcher.matches("10.0.0.2", "10.0.0.1"));
        assertTrue(Sl651IpMatcher.matches("10.0.0.0/24", "10.0.0.99"));
        assertFalse(Sl651IpMatcher.matches("10.0.1.0/24", "10.0.0.99"));
        assertTrue(Sl651IpMatcher.matches("10.0.0.1, 192.168.1.0/24", "192.168.1.8"));
        assertFalse(Sl651IpMatcher.matches("bad-entry", "10.0.0.1"));
    }

    @Test
    void authFailureTrackerLocksAndResets() {
        Sl651AuthFailureTracker tracker = new Sl651AuthFailureTracker(3, 60_000);
        String key = "0051300053|10.0.0.1";
        assertFalse(tracker.isLocked(key));
        tracker.onFailure(key);
        tracker.onFailure(key);
        assertFalse(tracker.isLocked(key));
        tracker.onFailure(key);
        assertTrue(tracker.isLocked(key));
        tracker.onSuccess(key);
        assertFalse(tracker.isLocked(key));
    }
}
