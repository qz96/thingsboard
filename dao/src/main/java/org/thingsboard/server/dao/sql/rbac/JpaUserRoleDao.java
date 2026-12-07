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
import org.thingsboard.server.common.data.rbac.UserRole;
import org.thingsboard.server.dao.model.sql.rbac.UserRoleEntity;
import org.thingsboard.server.dao.rbac.UserRoleDao;

import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class JpaUserRoleDao implements UserRoleDao {

    private final UserRoleRepository userRoleRepository;

    @Autowired
    public JpaUserRoleDao(UserRoleRepository userRoleRepository) {
        this.userRoleRepository = userRoleRepository;
    }

    @Override
    public List<UserRole> findByUserId(UUID userId) {
        return userRoleRepository.findByUserId(userId)
                .stream().map(UserRoleEntity::toData).toList();
    }

    @Override
    public List<UserRole> findByRoleId(UUID roleId) {
        return userRoleRepository.findByRoleId(roleId)
                .stream().map(UserRoleEntity::toData).toList();
    }

    @Override
    @Transactional
    public void replaceAllByUserId(UUID userId, List<UUID> roleIds) {
        userRoleRepository.deleteByUserId(userId);
        List<UserRoleEntity> entities = roleIds.stream()
                .map(roleId -> new UserRoleEntity(new UserRole(userId, roleId)))
                .toList();
        userRoleRepository.saveAll(entities);
    }

    @Override
    public long countByRoleId(UUID roleId) {
        return userRoleRepository.countByRoleId(roleId);
    }

    @Override
    @Transactional
    public void removeByRoleId(UUID roleId) {
        userRoleRepository.deleteByRoleId(roleId);
    }

}
