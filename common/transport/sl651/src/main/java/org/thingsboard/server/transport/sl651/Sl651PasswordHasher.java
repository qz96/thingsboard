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

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * SL651 帧密码的 HMAC-SHA256 工具。
 *
 * 规约里的密码是 2 字节无符号整数；这里统一按 4 位大写十六进制参与 HMAC，
 * 避免字节序差异，并让数据库只保存不可逆摘要。
 */
public final class Sl651PasswordHasher {

    private static final String ALGORITHM = "HmacSHA256";
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private Sl651PasswordHasher() {
    }

    public static String hash(String pepper, int password) {
        byte[] digest = hmac(pepper, password);
        return toHex(digest);
    }

    public static boolean matches(String expectedHex, String pepper, int password) {
        if (expectedHex == null || expectedHex.isBlank()) {
            return false;
        }
        byte[] expected = fromHex(expectedHex.trim());
        if (expected == null) {
            return false;
        }
        return MessageDigest.isEqual(expected, hmac(pepper, password));
    }

    private static byte[] hmac(String pepper, int password) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            byte[] key = (pepper == null ? "" : pepper).getBytes(StandardCharsets.UTF_8);
            mac.init(new SecretKeySpec(key, ALGORITHM));
            String value = String.format(Locale.ROOT, "%04X", password & 0xFFFF);
            return mac.doFinal(value.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) {
            throw new IllegalStateException("SL651 password HMAC 初始化失败", e);
        }
    }

    private static String toHex(byte[] bytes) {
        char[] chars = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 0xFF;
            chars[i * 2] = HEX[b >>> 4];
            chars[i * 2 + 1] = HEX[b & 0x0F];
        }
        return new String(chars);
    }

    private static byte[] fromHex(String value) {
        if ((value.length() & 1) != 0) {
            return null;
        }
        byte[] result = new byte[value.length() / 2];
        for (int i = 0; i < value.length(); i += 2) {
            int hi = Character.digit(value.charAt(i), 16);
            int lo = Character.digit(value.charAt(i + 1), 16);
            if (hi < 0 || lo < 0) {
                return null;
            }
            result[i / 2] = (byte) ((hi << 4) | lo);
        }
        return result;
    }
}
