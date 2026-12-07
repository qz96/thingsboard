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
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Component;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.rbac.Role;
import org.thingsboard.server.dao.model.sql.rbac.RoleEntity;
import org.thingsboard.server.dao.rbac.RoleDao;
import org.thingsboard.server.dao.sql.JpaAbstractDao;

import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class JpaRoleDao extends JpaAbstractDao<RoleEntity, Role> implements RoleDao {

    private final RoleRepository roleRepository;

    @Autowired
    public JpaRoleDao(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    @Override
    protected Class<RoleEntity> getEntityClass() {
        return RoleEntity.class;
    }

    @Override
    protected JpaRepository<RoleEntity, UUID> getRepository() {
        return roleRepository;
    }

    @Override
    public Role save(Role role) {
        return super.save(role.getTenantId(), role);
    }

    @Override
    public Role findById(RoleId roleId) {
        return roleRepository.findById(roleId.getId()).map(RoleEntity::toData).orElse(null);
    }

    @Override
    public List<Role> findAvailableRolesByTenantId(TenantId tenantId) {
        return roleRepository.findAvailableRolesByTenantId(tenantId.getId())
                .stream().map(RoleEntity::toData).toList();
    }

    @Override
    public List<Role> findPresetRoles() {
        return roleRepository.findByTenantIdIsNull()
                .stream().map(RoleEntity::toData).toList();
    }

    @Override
    public List<Role> findAllRoles() {
        return roleRepository.findAll()
                .stream().map(RoleEntity::toData).toList();
    }

    @Override
    public void removeById(UUID roleId) {
        roleRepository.deleteById(roleId);
    }

    @Override
    public long countByName(TenantId tenantId, String name) {
        if (tenantId == null) {
            return roleRepository.countByTenantIdIsNullAndName(name);
        }
        return roleRepository.countByTenantIdAndName(tenantId.getId(), name);
    }

}
