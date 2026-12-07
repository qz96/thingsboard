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
package org.thingsboard.server.service.security.rbac;

import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.security.permission.Resource;
import org.thingsboard.server.service.security.model.SecurityUser;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * RBAC 角色权限服务（判定核心，P2）。
 * <p>
 * 语义约定：
 * <ul>
 *     <li>用户绑定了角色 → 操作授权以角色权限矩阵（并集）为准，仅能在 Authority 基线内收缩</li>
 *     <li>用户未绑定任何角色 → 返回 null，由 {@code DefaultAccessControlService} 回落 Authority 硬编码矩阵（行为与改造前 100% 等价）</li>
 *     <li>SYS_ADMIN 不参与角色管控，始终全量放行</li>
 *     <li>只纳入 status=1（启用）且 base_authority 与用户 Authority 匹配的角色</li>
 * </ul>
 */
public interface RbacService {

    /**
     * 用户角色权限矩阵（并集）。key=Resource，value=操作名集合（含 'ALL' 语义）。
     *
     * @return 用户未绑定任何有效角色时返回 null（表示回落 Authority 默认矩阵）
     */
    Map<Resource, Set<String>> getUserOperations(SecurityUser user);

    /**
     * 判断操作是否被用户的角色授权。
     * 用户未绑定角色时恒返回 true（回落 Authority 硬编码矩阵判定）。
     */
    boolean isOperationGranted(SecurityUser user, Resource resource, Operation operation);

    /**
     * 用户绑定角色的所有菜单 id 并集。
     *
     * @return 用户未绑定任何有效角色时返回 null（表示回落前端默认菜单分配）
     */
    Set<UUID> getUserMenuIds(SecurityUser user);

    /**
     * 用户绑定角色发生变化后调用
     */
    void evictUser(UUID userId);

    /**
     * 角色权限矩阵/菜单分配变更后调用（驱逐所有绑定该角色的用户缓存）
     */
    void evictRole(UUID roleId);

    /**
     * 用户当前生效的角色数量（0 表示未绑定任何有效角色）
     */
    int getUserRoleCount(UUID userId, Authority authority);

}
