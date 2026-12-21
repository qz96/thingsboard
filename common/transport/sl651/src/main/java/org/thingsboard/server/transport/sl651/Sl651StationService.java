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

/**
 * 站码 → 设备/凭据的只读解析服务。
 *
 * 实现可以阻塞（例如直查数据库），调用方必须放在 transport executor 中执行，
 * 不得在 Netty event loop 上直接调用。
 */
public interface Sl651StationService {

    /**
     * 按站码查找映射；不存在返回 null。
     */
    Sl651StationInfo findStation(String stationCode);

    /**
     * 使指定站码缓存失效。
     */
    default void invalidate(String stationCode) {
    }

    /**
     * 0x49 改密成功后自动确认轮换（旧密码失效）。
     */
    default void confirmPasswordRotation(String stationCode) {
    }

    /**
     * 映射存储是否可用；false 时 enforce 模式应 fail-closed。
     */
    default boolean isAvailable() {
        return true;
    }
}
