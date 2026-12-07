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
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.thingsboard.server.common.data.BaseData;
import org.thingsboard.server.common.data.HasTenantId;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.common.data.validation.Length;
import org.thingsboard.server.common.data.validation.NoXss;

/**
 * 角色（RBAC 配置化改造）。
 * <p>
 * 字段约定：
 * <ul>
 *     <li>tenantId 为空表示系统预置角色（全租户共享）</li>
 *     <li>roleType：0=自定义 1=系统预置（权限矩阵由种子数据搬迁而来，不允许修改）</li>
 *     <li>baseAuthority：角色归属的基础身份，用户绑定角色时校验匹配</li>
 *     <li>status：1=启用 0=停用 -1=已删除（逻辑删除）</li>
 * </ul>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema
public class Role extends BaseData<RoleId> implements HasTenantId {

    private static final long serialVersionUID = 7313613094782441847L;

    private TenantId tenantId;

    @NoXss
    @Length(fieldName = "name")
    private String name;

    @Length(fieldName = "description", max = 1024)
    private String description;

    @Schema(description = "角色类型：0=自定义 1=系统预置(权限矩阵由种子数据搬迁而来)", allowableValues = "0,1")
    private int roleType;

    @Schema(description = "角色归属的基础身份", allowableValues = "SYS_ADMIN,TENANT_ADMIN,CUSTOMER_USER,TENANT_VIEWER")
    private Authority baseAuthority;

    @Schema(description = "状态：1=启用 0=停用 -1=已删除(逻辑删除)", allowableValues = "1,0,-1")
    private int status;

    public Role() {
        super();
    }

    public Role(RoleId id) {
        super(id);
    }

    @Override
    public TenantId getTenantId() {
        return tenantId;
    }

    public void setTenantId(TenantId tenantId) {
        this.tenantId = tenantId;
    }

}
