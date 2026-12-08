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

import com.google.common.net.InetAddresses;

import java.net.InetAddress;

/**
 * 站级 IP 白名单匹配。
 *
 * 支持逗号/分号分隔的精确 IP、CIDR 和 '*'；空名单视为不限制。
 */
public final class Sl651IpMatcher {

    private Sl651IpMatcher() {
    }

    public static boolean matches(String allowlist, String remoteIp) {
        if (allowlist == null || allowlist.isBlank() || remoteIp == null || remoteIp.isBlank()) {
            return true;
        }
        InetAddress remote;
        try {
            remote = InetAddresses.forString(remoteIp.trim());
        } catch (IllegalArgumentException e) {
            return false;
        }
        for (String raw : allowlist.split("[,;]")) {
            String entry = raw.trim();
            if (entry.isEmpty()) {
                continue;
            }
            if ("*".equals(entry)) {
                return true;
            }
            if (entry.contains("/")) {
                if (matchesCidr(entry, remote)) {
                    return true;
                }
            } else {
                try {
                    if (InetAddresses.forString(entry).equals(remote)) {
                        return true;
                    }
                } catch (IllegalArgumentException ignore) {
                    // 非法条目忽略，不影响其他条目
                }
            }
        }
        return false;
    }

    private static boolean matchesCidr(String cidr, InetAddress remote) {
        int slash = cidr.indexOf('/');
        if (slash <= 0) {
            return false;
        }
        try {
            InetAddress network = InetAddresses.forString(cidr.substring(0, slash));
            int prefix = Integer.parseInt(cidr.substring(slash + 1));
            byte[] networkBytes = network.getAddress();
            byte[] remoteBytes = remote.getAddress();
            if (networkBytes.length != remoteBytes.length || prefix < 0 || prefix > networkBytes.length * 8) {
                return false;
            }
            int fullBytes = prefix / 8;
            int remainingBits = prefix % 8;
            for (int i = 0; i < fullBytes; i++) {
                if (networkBytes[i] != remoteBytes[i]) {
                    return false;
                }
            }
            if (remainingBits == 0) {
                return true;
            }
            int mask = 0xFF << (8 - remainingBits);
            return (networkBytes[fullBytes] & mask) == (remoteBytes[fullBytes] & mask);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
