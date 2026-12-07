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

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.rbac.Role;
import org.thingsboard.server.common.data.rbac.RolePermission;
import org.thingsboard.server.common.data.rbac.UserRole;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.rbac.RoleDao;
import org.thingsboard.server.dao.rbac.RoleMenuDao;
import org.thingsboard.server.dao.rbac.RolePermissionDao;
import org.thingsboard.server.dao.rbac.UserRoleDao;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.security.permission.Resource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
@Slf4j
public class DefaultRbacService implements RbacService {

    /**
     * 缓存 TTL：集群环境下角色变更经广播驱逐 + 该 TTL 兜底，保证最迟 60s 生效
     */
    private static final long CACHE_TTL_SECONDS = 60;

    private final RoleDao roleDao;
    private final UserRoleDao userRoleDao;
    private final RolePermissionDao rolePermissionDao;
    private final RoleMenuDao roleMenuDao;

    private final Cache<UUID, UserRbacEntry> userCache = Caffeine.newBuilder()
            .expireAfterWrite(CACHE_TTL_SECONDS, TimeUnit.SECONDS)
            .build();

    @Autowired
    public DefaultRbacService(RoleDao roleDao, UserRoleDao userRoleDao,
                              RolePermissionDao rolePermissionDao, RoleMenuDao roleMenuDao) {
        this.roleDao = roleDao;
        this.userRoleDao = userRoleDao;
        this.rolePermissionDao = rolePermissionDao;
        this.roleMenuDao = roleMenuDao;
    }

    @Override
    public Map<Resource, Set<String>> getUserOperations(SecurityUser user) {
        return resolve(user).operations();
    }

    @Override
    public boolean isOperationGranted(SecurityUser user, Resource resource, Operation operation) {
        Map<Resource, Set<String>> operations = getUserOperations(user);
        if (operations == null) {
            // 用户未绑定任何角色 → 回落 Authority 硬编码矩阵（由 DefaultAccessControlService 原逻辑判定）
            return true;
        }
        Set<String> granted = operations.get(resource);
        if (granted == null) {
            return false;
        }
        return granted.contains(Operation.ALL.name()) || granted.contains(operation.name());
    }

    @Override
    public Set<UUID> getUserMenuIds(SecurityUser user) {
        return resolve(user).menuIds();
    }

    @Override
    public void evictUser(UUID userId) {
        userCache.invalidate(userId);
    }

    @Override
    public void evictRole(UUID roleId) {
        List<UserRole> bindings = userRoleDao.findByRoleId(roleId);
        for (UserRole binding : bindings) {
            userCache.invalidate(binding.getUserId());
        }
        log.debug("Evicted RBAC cache for {} users bound to role {}", bindings.size(), roleId);
    }

    @Override
    public int getUserRoleCount(UUID userId, Authority authority) {
        List<Role> roles = getEffectiveRoles(userId, authority);
        return roles.size();
    }

    private UserRbacEntry resolve(SecurityUser user) {
        UUID userId = user.getId().getId();
        UserRbacEntry entry = userCache.getIfPresent(userId);
        if (entry == null) {
            entry = load(user);
            userCache.put(userId, entry);
        }
        return entry;
    }

    private UserRbacEntry load(SecurityUser user) {
        UUID userId = user.getId().getId();
        List<Role> roles = getEffectiveRoles(userId, user.getAuthority());

        if (roles.isEmpty()) {
            return UserRbacEntry.noRoles();
        }

        Map<Resource, Set<String>> operations = new HashMap<>();
        Set<UUID> menuIds = new HashSet<>();
        for (Role role : roles) {
            UUID roleId = role.getId().getId();
            for (RolePermission permission : rolePermissionDao.findByRoleId(roleId)) {
                try {
                    Resource resource = Resource.valueOf(permission.getResource());
                    operations.computeIfAbsent(resource, k -> new HashSet<>()).add(permission.getOperation());
                } catch (IllegalArgumentException e) {
                    log.warn("Unknown resource [{}] in role [{}], skipping", permission.getResource(), roleId);
                }
            }
            menuIds.addAll(roleMenuDao.findMenuIdsByRoleId(roleId));
        }
        return new UserRbacEntry(operations, menuIds);
    }

    private List<Role> getEffectiveRoles(UUID userId, Authority authority) {
        List<Role> effective = new ArrayList<>();
        for (UserRole binding : userRoleDao.findByUserId(userId)) {
            Role role = roleDao.findById(new RoleId(binding.getRoleId()));
            if (role == null || role.getStatus() != 1) {
                continue; // 角色 已删除(逻辑删除)/停用
            }
            if (role.getBaseAuthority() != authority) {
                log.warn("Role [{}] base_authority [{}] does not match user authority [{}], skipping",
                        role.getId(), role.getBaseAuthority(), authority);
                continue;
            }
            effective.add(role);
        }
        return effective;
    }

    /**
     * 用户 RBAC 解析结果缓存条目。operations == null 表示未绑定角色（回落默认矩阵）
     */
    private record UserRbacEntry(Map<Resource, Set<String>> operations, Set<UUID> menuIds) {

        static UserRbacEntry noRoles() {
            return new UserRbacEntry(null, null);
        }

    }

}
