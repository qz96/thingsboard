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
package org.thingsboard.server.dao.model.sql.rbac;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.rbac.Role;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.model.BaseSqlEntity;
import org.thingsboard.server.dao.model.ModelConstants;

import java.util.UUID;

import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_BASE_AUTHORITY_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_DESCRIPTION_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_NAME_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_STATUS_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_TABLE_NAME;
import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_TYPE_PROPERTY;

@Data
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = TB_ROLE_TABLE_NAME)
public final class RoleEntity extends BaseSqlEntity<Role> {

    @Column(name = ModelConstants.TENANT_ID_PROPERTY, columnDefinition = "uuid")
    private UUID tenantId;

    @Column(name = TB_ROLE_NAME_PROPERTY)
    private String name;

    @Column(name = TB_ROLE_DESCRIPTION_PROPERTY)
    private String description;

    @Column(name = TB_ROLE_TYPE_PROPERTY)
    private int roleType;

    @Column(name = TB_ROLE_BASE_AUTHORITY_PROPERTY)
    private String baseAuthority;

    @Column(name = TB_ROLE_STATUS_PROPERTY)
    private int status;

    public RoleEntity() {
        super();
    }

    public RoleEntity(Role role) {
        if (role.getId() != null) {
            this.setUuid(role.getId().getId());
        }
        this.setCreatedTime(role.getCreatedTime());
        this.tenantId = getTenantUuid(role.getTenantId());
        this.name = role.getName();
        this.description = role.getDescription();
        this.roleType = role.getRoleType();
        this.baseAuthority = role.getBaseAuthority() != null ? role.getBaseAuthority().name() : null;
        this.status = role.getStatus();
    }

    @Override
    public Role toData() {
        Role role = new Role(new RoleId(this.getUuid()));
        role.setCreatedTime(this.getCreatedTime());
        role.setTenantId(getTenantId(tenantId));
        role.setName(name);
        role.setDescription(description);
        role.setRoleType(roleType);
        role.setBaseAuthority(baseAuthority != null ? Authority.valueOf(baseAuthority) : null);
        role.setStatus(status);
        return role;
    }

}
