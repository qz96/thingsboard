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

import lombok.Data;

import java.util.UUID;

/**
 * SL651 站码映射与鉴权信息。
 *
 * 只读快照，由 {@link Sl651StationService} 从 sl651_station 表加载。
 */
@Data
public class Sl651StationInfo {

    public static final String STATE_PENDING = "PENDING";
    public static final String STATE_ACTIVE = "ACTIVE";
    public static final String STATE_ROTATING = "ROTATING";

    private String stationCode;
    private UUID tenantId;
    private UUID deviceId;
    /** 仅作查询索引；网关归属以 TB Created 关系与 device.additionalInfo.lastConnectedGateway 为准 */
    private UUID gatewayDeviceId;
    /** TB 设备 ACCESS_TOKEN，仅内部使用，不写日志 */
    private String accessToken;
    private String passwordHmac;
    private String previousPasswordHmac;
    private String passwordState;
    private Long passwordRotatedTime;
    private String ipAllowlist;
    private int echoCapable;
    private boolean enabled;
    private long version;

    public boolean hasPassword() {
        return passwordHmac != null && !passwordHmac.isBlank();
    }

    public boolean isRotating() {
        return STATE_ROTATING.equalsIgnoreCase(passwordState);
    }

    public boolean isPending() {
        return passwordState == null || STATE_PENDING.equalsIgnoreCase(passwordState);
    }
}
