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
import org.thingsboard.server.common.data.rbac.MenuInfo;
import org.thingsboard.server.dao.model.BaseSqlEntity;
import org.thingsboard.server.dao.model.ModelConstants;

import java.util.UUID;

import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_ICON_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_MENU_ID_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_TABLE_NAME;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_NAME_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_PARENT_ID_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_PATH_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_SORT_ORDER_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_STATUS_PROPERTY;
import static org.thingsboard.server.dao.model.ModelConstants.TB_MENU_TYPE_PROPERTY;

@Data
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = TB_MENU_TABLE_NAME)
public final class MenuEntity extends BaseSqlEntity<MenuInfo> {

    @Column(name = TB_MENU_MENU_ID_PROPERTY)
    private String menuId;

    @Column(name = TB_MENU_PARENT_ID_PROPERTY, columnDefinition = "uuid")
    private UUID parentId;

    @Column(name = TB_MENU_NAME_PROPERTY)
    private String name;

    @Column(name = TB_MENU_PATH_PROPERTY)
    private String path;

    @Column(name = TB_MENU_ICON_PROPERTY)
    private String icon;

    @Column(name = TB_MENU_TYPE_PROPERTY)
    private int menuType;

    @Column(name = TB_MENU_SORT_ORDER_PROPERTY)
    private int sortOrder;

    @Column(name = TB_MENU_STATUS_PROPERTY)
    private int status;

    @Column(name = "updated_time")
    private Long updatedTime;

    public MenuEntity() {
        super();
    }

    public MenuEntity(MenuInfo menuInfo) {
        if (menuInfo.getId() != null) {
            this.setUuid(menuInfo.getId());
        }
        this.setCreatedTime(menuInfo.getCreatedTime());
        this.menuId = menuInfo.getMenuId();
        this.parentId = menuInfo.getParentId();
        this.name = menuInfo.getName();
        this.path = menuInfo.getPath();
        this.icon = menuInfo.getIcon();
        this.menuType = menuInfo.getMenuType();
        this.sortOrder = menuInfo.getSortOrder();
        this.status = menuInfo.getStatus();
    }

    @Override
    public MenuInfo toData() {
        MenuInfo menuInfo = new MenuInfo();
        menuInfo.setId(this.getUuid());
        menuInfo.setCreatedTime(this.getCreatedTime());
        menuInfo.setMenuId(menuId);
        menuInfo.setParentId(parentId);
        menuInfo.setName(name);
        menuInfo.setPath(path);
        menuInfo.setIcon(icon);
        menuInfo.setMenuType(menuType);
        menuInfo.setSortOrder(sortOrder);
        menuInfo.setStatus(status);
        return menuInfo;
    }

}
