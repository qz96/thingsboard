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
package org.thingsboard.server.dao.rbac;

import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.rbac.Role;

import java.util.List;
import java.util.UUID;

/**
 * 角色 Dao（RBAC 配置化改造）。
 */
public interface RoleDao {

    Role save(Role role);

    Role findById(RoleId roleId);

    /**
     * 租户可用角色 = 租户自有角色 + 系统预置角色（tenant_id 为空）
     */
    List<Role> findAvailableRolesByTenantId(TenantId tenantId);

    List<Role> findPresetRoles();

    /**
     * 全量角色（含各租户自有角色），仅 SYS_ADMIN 查询使用
     */
    List<Role> findAllRoles();

    void removeById(UUID roleId);

    long countByName(TenantId tenantId, String name);

}
