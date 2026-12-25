/**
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
package org.thingsboard.server.service.attributepush.model;

import lombok.Data;

import java.util.UUID;

/**
 * 属性下发任务逐设备记录（对应表 attribute_push_task_item）。
 */
@Data
public class AttributePushTaskItem {

    private UUID id;

    private UUID taskId;

    private UUID tenantId;

    private UUID deviceId;

    private String deviceName;

    /**
     * 状态：0=待执行 1=执行中 2=成功 3=失败。
     */
    private int status;

    private String errorMsg;

    private int attempts;

    private long createdTime;

    private Long lastTime;

}
