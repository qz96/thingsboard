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

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Data;

import java.util.UUID;

/**
 * 属性下发任务（对应表 attribute_push_task）。
 */
@Data
public class AttributePushTask {

    private UUID id;

    private UUID tenantId;

    private String name;

    private String scope;

    private JsonNode attributes;

    private JsonNode deviceFilter;

    private JsonNode onlyKeys;

    private boolean autoIncVersion;

    private int totalCnt;

    private int successCnt;

    private int failCnt;

    /**
     * 任务状态：0=待执行 1=执行中 2=已完成 3=已取消。
     */
    private int status;

    private String creator;

    private long createdTime;

    private Long updatedTime;

}
