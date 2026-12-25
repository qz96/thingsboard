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

import java.util.List;

/**
 * 创建属性下发任务请求体。
 */
@Data
public class CreateAttributePushTaskRequest {

    private String name;

    /**
     * 属性 scope，仅允许 SHARED_SCOPE / SERVER_SCOPE。
     */
    private String scope;

    /**
     * 下发的属性内容（JSON 对象，每个 key 一个属性）。
     */
    private JsonNode attributes;

    /**
     * 目标设备筛选条件。
     */
    private AttributePushDeviceFilter deviceFilter;

    /**
     * 仅覆盖指定 key 列表，null/空 = 全部覆盖。
     */
    private List<String> onlyKeys;

    /**
     * 是否对 configVersion 自动递增（按设备当前值+1，设备无该属性时从 1 开始）。
     */
    private Boolean autoIncVersion;

}
