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
import org.thingsboard.server.dao.model.sql.rbac.RoleMenuEntity;
import org.thingsboard.server.dao.rbac.RoleMenuDao;

import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class JpaRoleMenuDao implements RoleMenuDao {

    private final RoleMenuRepository roleMenuRepository;

    @Autowired
    public JpaRoleMenuDao(RoleMenuRepository roleMenuRepository) {
        this.roleMenuRepository = roleMenuRepository;
    }

    @Override
    public List<UUID> findMenuIdsByRoleId(UUID roleId) {
        return roleMenuRepository.findByRoleId(roleId)
                .stream().map(RoleMenuEntity::getMenuId).toList();
    }

    @Override
    @Transactional
    public void replaceAll(UUID roleId, List<UUID> menuIds) {
        roleMenuRepository.deleteByRoleId(roleId);
        List<RoleMenuEntity> entities = menuIds.stream()
                .map(menuId -> new RoleMenuEntity(roleId, menuId))
                .toList();
        roleMenuRepository.saveAll(entities);
    }

    @Override
    public long countByRoleId(UUID roleId) {
        return roleMenuRepository.countByRoleId(roleId);
    }

}
