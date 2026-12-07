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
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.UUID;

import static org.thingsboard.server.dao.model.ModelConstants.MENU_ID_COLUMN;
import static org.thingsboard.server.dao.model.ModelConstants.ROLE_ID_COLUMN;
import static org.thingsboard.server.dao.model.ModelConstants.TB_ROLE_MENU_TABLE_NAME;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = TB_ROLE_MENU_TABLE_NAME)
@IdClass(RoleMenuCompositeKey.class)
public final class RoleMenuEntity implements Serializable {

    private static final long serialVersionUID = -2792524235155006472L;

    @Id
    private UUID roleId;

    @Id
    @Column(name = MENU_ID_COLUMN)
    private UUID menuId;

}
