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

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.thingsboard.server.dao.model.sql.rbac.RoleEntity;

import java.util.List;
import java.util.UUID;

public interface RoleRepository extends JpaRepository<RoleEntity, UUID> {

    List<RoleEntity> findByTenantId(UUID tenantId);

    List<RoleEntity> findByTenantIdIsNull();

    long countByTenantIdIsNullAndName(String name);

    /**
     * 租户可用角色 = 租户自有角色 + 系统预置角色（tenant_id 为空）
     */
    @Query("SELECT r FROM RoleEntity r WHERE r.tenantId = :tenantId OR r.tenantId IS NULL")
    List<RoleEntity> findAvailableRolesByTenantId(@Param("tenantId") UUID tenantId);

    long countByTenantIdAndName(UUID tenantId, String name);

}
