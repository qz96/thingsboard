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
package org.thingsboard.server.common.data.rbac;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 角色-权限矩阵项（RBAC 配置化改造）。
 * <p>
 * resource 与 operation 分别对应后端 {@code Resource}/{@code Operation} 枚举名，
 * 如 ('DEVICE', 'READ') 表示允许对该角色读取设备。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema
public class RolePermission implements Serializable {

    private static final long serialVersionUID = 8541656713246931356L;

    @Schema(description = "资源枚举名，对应 Resource 枚举", example = "DEVICE")
    private String resource;

    @Schema(description = "操作枚举名，对应 Operation 枚举", example = "READ")
    private String operation;

}
