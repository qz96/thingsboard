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

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 按「站码 + 来源 IP」统计认证失败，超过阈值后在窗口内锁定。
 */
public class Sl651AuthFailureTracker {

    private final int maxFailures;
    private final long windowMs;
    private final ConcurrentMap<String, Window> windows = new ConcurrentHashMap<>();

    public Sl651AuthFailureTracker(int maxFailures, long windowMs) {
        this.maxFailures = Math.max(1, maxFailures);
        this.windowMs = Math.max(1000, windowMs);
    }

    public boolean isLocked(String key) {
        Window window = windows.get(key);
        if (window == null) {
            return false;
        }
        synchronized (window) {
            prune(window);
            return window.failures >= maxFailures;
        }
    }

    public void onFailure(String key) {
        Window window = windows.computeIfAbsent(key, k -> new Window());
        synchronized (window) {
            prune(window);
            window.failures++;
            window.lastFailure = System.currentTimeMillis();
        }
    }

    public void onSuccess(String key) {
        windows.remove(key);
    }

    private void prune(Window window) {
        if (window.failures > 0 && System.currentTimeMillis() - window.lastFailure > windowMs) {
            window.failures = 0;
        }
    }

    private static final class Window {
        private int failures;
        private long lastFailure;
    }
}
