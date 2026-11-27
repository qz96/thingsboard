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

import org.thingsboard.server.common.data.rbac.UserRole;

import java.util.List;
import java.util.UUID;

/**
 * 用户-角色绑定 Dao（RBAC 配置化改造）。
 */
public interface UserRoleDao {

    List<UserRole> findByUserId(UUID userId);

    List<UserRole> findByRoleId(UUID roleId);

    /**
     * 全量替换指定用户的角色绑定（先删后插）
     */
    void replaceAllByUserId(UUID userId, List<UUID> roleIds);

    long countByRoleId(UUID roleId);

    /**
     * 删除指定角色下的所有用户绑定（角色删除时调用）
     */
    void removeByRoleId(UUID roleId);

}
