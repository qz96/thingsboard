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
import org.thingsboard.server.common.data.rbac.MenuInfo;
import org.thingsboard.server.dao.model.sql.rbac.MenuEntity;
import org.thingsboard.server.dao.rbac.MenuDao;

import java.util.List;
import java.util.UUID;

@Component
@Slf4j
public class JpaMenuDao implements MenuDao {

    private final MenuRepository menuRepository;

    @Autowired
    public JpaMenuDao(MenuRepository menuRepository) {
        this.menuRepository = menuRepository;
    }

    @Override
    public MenuInfo save(MenuInfo menuInfo) {
        MenuEntity menuEntity = new MenuEntity(menuInfo);
        if (menuInfo.getId() != null) {
            menuRepository.findById(menuInfo.getId()).ifPresent(existing -> {
                menuEntity.setCreatedTime(existing.getCreatedTime());
                menuEntity.setUpdatedTime(System.currentTimeMillis());
            });
        }
        return menuRepository.save(menuEntity).toData();
    }

    @Override
    public MenuInfo findById(UUID id) {
        return menuRepository.findById(id).map(MenuEntity::toData).orElse(null);
    }

    @Override
    public MenuInfo findByMenuId(String menuId) {
        return menuRepository.findByMenuId(menuId).map(MenuEntity::toData).orElse(null);
    }

    @Override
    public List<MenuInfo> findAll() {
        return menuRepository.findAllByOrderBySortOrderAsc()
                .stream().map(MenuEntity::toData).toList();
    }

    @Override
    public void removeById(UUID id) {
        menuRepository.deleteById(id);
    }

}
