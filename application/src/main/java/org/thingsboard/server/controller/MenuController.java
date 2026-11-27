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
package org.thingsboard.server.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.rbac.MenuInfo;
import org.thingsboard.server.service.security.rbac.RbacManagementService;

import java.util.List;
import java.util.UUID;

/**
 * 菜单目录管理接口（RBAC 配置化改造，P3）。
 * 目录维护仅 SYS_ADMIN；TENANT_ADMIN 可读（用于角色配置勾选）。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class MenuController extends BaseController {

    private final RbacManagementService rbacManagementService;

    @Operation(summary = "Get all menus (full catalog, sorted by sort order)")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @GetMapping("/menu")
    public List<MenuInfo> getAllMenus() {
        return rbacManagementService.getAllMenus();
    }

    @Operation(summary = "Create or update menu entry")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN')")
    @PostMapping("/menu")
    public MenuInfo saveMenu(@RequestBody MenuInfo menuInfo) throws org.thingsboard.server.common.data.exception.ThingsboardException {
        return rbacManagementService.saveMenu(menuInfo);
    }

    @Operation(summary = "Delete menu entry (logical delete)")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN')")
    @DeleteMapping("/menu/{menuId}")
    public void deleteMenu(@PathVariable("menuId") UUID menuId) throws org.thingsboard.server.common.data.exception.ThingsboardException {
        rbacManagementService.deleteMenu(menuId);
    }

}
