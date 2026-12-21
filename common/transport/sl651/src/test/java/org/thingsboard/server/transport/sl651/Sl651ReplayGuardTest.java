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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Sl651ReplayGuardTest {

    @Test
    void sameRequestIdIsTreatedAsRetry() {
        Sl651ReplayGuard guard = new Sl651ReplayGuard(60_000);
        String fp = Sl651ReplayGuard.fingerprint("0051300053", 0x4A, "20261208120000");
        assertTrue(guard.allow(fp, 100));
        assertTrue(guard.allow(fp, 100));
    }

    @Test
    void duplicateCommandFromDifferentRequestIsBlocked() {
        Sl651ReplayGuard guard = new Sl651ReplayGuard(60_000);
        String fp = Sl651ReplayGuard.fingerprint("0051300053", 0x49, "new-password");
        assertTrue(guard.allow(fp, 100));
        assertFalse(guard.allow(fp, 101));
    }

    @Test
    void commandIsAllowedAgainAfterTtlExpires() throws InterruptedException {
        Sl651ReplayGuard guard = new Sl651ReplayGuard(20);
        String fp = Sl651ReplayGuard.fingerprint("0051300053", 0x4A, "20261208120000");
        assertTrue(guard.allow(fp, 100));
        Thread.sleep(60);
        assertTrue(guard.allow(fp, 101));
    }

    @Test
    void zeroTtlDisablesReplayProtection() {
        Sl651ReplayGuard guard = new Sl651ReplayGuard(0);
        String fp = Sl651ReplayGuard.fingerprint("0051300053", 0x49, "new-password");
        assertTrue(guard.allow(fp, 100));
        assertTrue(guard.allow(fp, 101));
    }

    @Test
    void fingerprintDiffersByStationFunctionOrPayload() {
        String base = Sl651ReplayGuard.fingerprint("0051300053", 0x49, "pwd");
        assertNotEquals(base, Sl651ReplayGuard.fingerprint("0051300054", 0x49, "pwd"));
        assertNotEquals(base, Sl651ReplayGuard.fingerprint("0051300053", 0x4A, "pwd"));
        assertNotEquals(base, Sl651ReplayGuard.fingerprint("0051300053", 0x49, "pwd2"));
    }
}
