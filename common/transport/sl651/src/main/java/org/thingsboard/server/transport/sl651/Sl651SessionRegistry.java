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

import io.netty.channel.ChannelHandlerContext;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 站码 → 活动连接登记，防止同一站码在多条连接上双活。
 */
public class Sl651SessionRegistry {

    private final ConcurrentMap<String, ChannelHandlerContext> sessions = new ConcurrentHashMap<>();

    /**
     * @return true 表示当前连接获得该站码；false 表示已被其他活动连接占用且策略为 reject。
     */
    public boolean register(String stationCode, ChannelHandlerContext ctx, boolean replace) {
        AtomicBoolean accepted = new AtomicBoolean(false);
        java.util.concurrent.atomic.AtomicReference<ChannelHandlerContext> toClose =
                new java.util.concurrent.atomic.AtomicReference<>();
        sessions.compute(stationCode, (key, existing) -> {
            if (existing == null || existing == ctx || !existing.channel().isActive()) {
                accepted.set(true);
                return ctx;
            }
            if (replace) {
                toClose.set(existing);
                accepted.set(true);
                return ctx;
            }
            return existing;
        });
        ChannelHandlerContext old = toClose.get();
        if (old != null) {
            old.close();
        }
        return accepted.get();
    }

    public void unregister(String stationCode, ChannelHandlerContext ctx) {
        if (stationCode != null) {
            sessions.remove(stationCode, ctx);
        }
    }
}
