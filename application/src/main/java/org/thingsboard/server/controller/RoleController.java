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
import io.swagger.v3.oas.annotations.Parameter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.rbac.Role;
import org.thingsboard.server.common.data.rbac.RolePermission;
import org.thingsboard.server.service.security.rbac.RbacManagementService;

import java.util.List;
import java.util.UUID;

/**
 * 角色管理接口（RBAC 配置化改造，P3）。
 * 角色定义、权限矩阵与菜单分配统一只读，仅保留查看和用户-角色绑定。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Slf4j
public class RoleController extends BaseController {

    private final RbacManagementService rbacManagementService;

    @Operation(summary = "Get role by id")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @GetMapping("/role/{roleId}")
    public Role getRoleById(@PathVariable("roleId") String strRoleId) throws ThingsboardException {
        return rbacManagementService.getRoleById(getCurrentUser(), new RoleId(toUUID(strRoleId)));
    }

    @Operation(summary = "Query roles available to current user (own tenant roles + preset roles)")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @GetMapping("/roles")
    public PageData<Role> getRoles(@RequestParam int pageSize,
                                   @RequestParam int page,
                                   @RequestParam(required = false) String textSearch) throws ThingsboardException {
        PageLink pageLink = new PageLink(pageSize, page, textSearch);
        return rbacManagementService.findRoles(getCurrentUser(), pageLink);
    }

    @Operation(summary = "Create or update role")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @PostMapping("/role")
    public Role saveRole(@RequestBody Role role) throws ThingsboardException {
        throw new ThingsboardException("角色管理已改为只读", ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Operation(summary = "Delete role (logical delete; preset roles cannot be deleted)")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @DeleteMapping("/role/{roleId}")
    public void deleteRole(@PathVariable("roleId") String strRoleId) throws ThingsboardException {
        throw new ThingsboardException("角色管理已改为只读", ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Operation(summary = "Get role permission matrix")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @GetMapping("/role/{roleId}/permissions")
    public List<RolePermission> getRolePermissions(@PathVariable("roleId") String strRoleId) throws ThingsboardException {
        return rbacManagementService.getRolePermissions(new RoleId(toUUID(strRoleId)));
    }

    @Operation(summary = "Save role permission matrix (preset roles are read-only)")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @PutMapping("/role/{roleId}/permissions")
    public void saveRolePermissions(@PathVariable("roleId") String strRoleId,
                                    @RequestBody List<RolePermission> permissions) throws ThingsboardException {
        throw new ThingsboardException("角色管理已改为只读", ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Operation(summary = "Get menus assigned to role")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @GetMapping("/role/{roleId}/menus")
    public List<UUID> getRoleMenus(@PathVariable("roleId") String strRoleId) throws ThingsboardException {
        return rbacManagementService.getRoleMenus(new RoleId(toUUID(strRoleId)));
    }

    @Operation(summary = "Save menus assigned to role (preset roles are read-only)")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @PutMapping("/role/{roleId}/menus")
    public void saveRoleMenus(@PathVariable("roleId") String strRoleId,
                              @RequestBody List<UUID> menuIds) throws ThingsboardException {
        throw new ThingsboardException("角色管理已改为只读", ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Operation(summary = "Get roles bound to user")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @GetMapping("/user/{userId}/roles")
    public List<Role> getUserRoles(@PathVariable("userId") String userId) throws ThingsboardException {
        return rbacManagementService.getUserRoles(getCurrentUser(),
                new org.thingsboard.server.common.data.id.UserId(UUID.fromString(userId)));
    }

    @Operation(summary = "Replace roles bound to user")
    @PreAuthorize("hasAnyAuthority('SYS_ADMIN', 'TENANT_ADMIN')")
    @PutMapping("/user/{userId}/roles")
    public void setUserRoles(@PathVariable("userId") String userId,
                             @RequestBody List<String> roleIds) throws ThingsboardException {
        List<RoleId> ids = roleIds.stream().map(id -> new RoleId(UUID.fromString(id))).toList();
        rbacManagementService.setUserRoles(getCurrentUser(),
                new org.thingsboard.server.common.data.id.UserId(UUID.fromString(userId)), ids);
    }

}
