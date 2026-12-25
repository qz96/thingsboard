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

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.Data;
import org.thingsboard.server.common.data.id.CustomerId;
import org.thingsboard.server.common.data.id.DeviceProfileId;
import org.thingsboard.server.common.data.id.TenantId;

/**
 * 属性下发任务的目标设备筛选条件（与设备列表接口的筛选维度一致）。
 * <p>
 * 实体 id 字段同时兼容纯 UUID 字符串与 {"entityType","id"} 对象两种 JSON 形式
 * （TB 原生 EntityIdDeserializer 只支持对象形式，见 {@link UuidOrEntityIdDeserializer}）。
 */
@Data
public class AttributePushDeviceFilter {

    @JsonDeserialize(using = UuidOrEntityIdDeserializer.class)
    private TenantId tenantId;

    @JsonDeserialize(using = UuidOrEntityIdDeserializer.class)
    private DeviceProfileId deviceProfileId;

    @JsonDeserialize(using = UuidOrEntityIdDeserializer.class)
    private CustomerId customerId;

    private String type;

    private Boolean active;

    private String textSearch;

}
