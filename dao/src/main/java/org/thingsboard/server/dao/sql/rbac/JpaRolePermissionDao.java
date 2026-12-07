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
package org.thingsboard.server.dao.sql.rbac;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.thingsboard.server.common.data.rbac.RolePermission;
import org.thingsboard.server.dao.rbac.RolePermissionDao;
import org.thingsboard.server.dao.model.sql.rbac.RolePermissionEntity;

import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class JpaRolePermissionDao implements RolePermissionDao {

    private final RolePermissionRepository rolePermissionRepository;

    @Autowired
    public JpaRolePermissionDao(RolePermissionRepository rolePermissionRepository) {
        this.rolePermissionRepository = rolePermissionRepository;
    }

    @Override
    public List<RolePermission> findByRoleId(UUID roleId) {
        return rolePermissionRepository.findByRoleId(roleId)
                .stream().map(RolePermissionEntity::toData).toList();
    }

    @Override
    @Transactional
    public void replaceAll(UUID roleId, List<RolePermission> permissions) {
        rolePermissionRepository.deleteByRoleId(roleId);
        List<RolePermissionEntity> entities = permissions.stream()
                .map(permission -> new RolePermissionEntity(permission, roleId))
                .toList();
        rolePermissionRepository.saveAll(entities);
    }

    @Override
    public long countByRoleId(UUID roleId) {
        return rolePermissionRepository.countByRoleId(roleId);
    }

}
