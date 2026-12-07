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
package org.thingsboard.server.service.security.rbac;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.rbac.MenuInfo;
import org.thingsboard.server.common.data.rbac.Role;
import org.thingsboard.server.common.data.rbac.RolePermission;
import org.thingsboard.server.common.data.rbac.UserRole;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.rbac.MenuDao;
import org.thingsboard.server.dao.rbac.RoleDao;
import org.thingsboard.server.dao.rbac.RoleMenuDao;
import org.thingsboard.server.dao.rbac.RolePermissionDao;
import org.thingsboard.server.dao.rbac.UserRoleDao;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.security.permission.Resource;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * RBAC 管理业务规则层（P3）：
 * - 角色 CRUD（预置角色保护、重名校验、逻辑删除 status=-1）
 * - 角色权限矩阵 / 菜单分配维护（预置角色只读）
 * - 用户-角色绑定（校验角色归属与用户归属）
 * - 菜单目录管理（SYS_ADMIN）
 * 全部变更操作同步驱逐 RbacService 缓存，保证最迟 60s 生效
 */
@Service
@Slf4j
public class RbacManagementService {

    public static final int ROLE_TYPE_PRESET = 1;
    public static final int ROLE_TYPE_CUSTOM = 2;
    public static final int STATUS_ENABLED = 1;
    public static final int STATUS_DELETED = -1;

    private final RoleDao roleDao;
    private final MenuDao menuDao;
    private final RolePermissionDao rolePermissionDao;
    private final RoleMenuDao roleMenuDao;
    private final UserRoleDao userRoleDao;
    private final UserService userService;
    private final RbacService rbacService;

    @Autowired
    public RbacManagementService(RoleDao roleDao, MenuDao menuDao,
                                 RolePermissionDao rolePermissionDao, RoleMenuDao roleMenuDao,
                                 UserRoleDao userRoleDao, UserService userService, RbacService rbacService) {
        this.roleDao = roleDao;
        this.menuDao = menuDao;
        this.rolePermissionDao = rolePermissionDao;
        this.roleMenuDao = roleMenuDao;
        this.userRoleDao = userRoleDao;
        this.userService = userService;
        this.rbacService = rbacService;
    }

    // ==================== 角色 ====================

    public Role getRoleById(SecurityUser user, RoleId roleId) throws ThingsboardException {
        Role role = roleDao.findById(roleId);
        if (role == null || role.getStatus() == STATUS_DELETED) {
            throw new ThingsboardException("Role not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        checkRoleReadable(user, role);
        return role;
    }

    public PageData<Role> findRoles(SecurityUser user, PageLink pageLink) {
        List<Role> roles;
        if (user.getAuthority() == Authority.SYS_ADMIN) {
            roles = roleDao.findAllRoles();
        } else {
            roles = roleDao.findAvailableRolesByTenantId(user.getTenantId());
        }
        List<Role> available = roles.stream()
                .filter(r -> r.getStatus() != STATUS_DELETED)
                .toList();
        List<Role> filtered = pageLink.getTextSearch() != null ? available.stream()
                .filter(r -> r.getName() != null && r.getName().toLowerCase().contains(pageLink.getTextSearch().toLowerCase()))
                .toList() : available;
        return paginate(filtered, pageLink);
    }

    public Role saveRole(SecurityUser user, Role role) throws ThingsboardException {
        if (user.getAuthority() != Authority.SYS_ADMIN && user.getAuthority() != Authority.TENANT_ADMIN) {
            permissionDenied();
        }
        if (role.getName() == null || role.getName().isBlank()) {
            throw new ThingsboardException("Role name must not be empty!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (role.getBaseAuthority() == null) {
            throw new ThingsboardException("Role base authority must not be empty!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }

        if (role.getId() == null) {
            // 新建
            if (user.getAuthority() == Authority.TENANT_ADMIN) {
                role.setTenantId(user.getTenantId());
                if (role.getRoleType() == ROLE_TYPE_PRESET) {
                    throw new ThingsboardException("Only SYS_ADMIN can create preset roles!", ThingsboardErrorCode.PERMISSION_DENIED);
                }
            } else {
                // SYS_ADMIN 创建系统级角色（tenant_id 为空）
                role.setTenantId(null);
            }
            role.setRoleType(role.getRoleType() == 0 ? ROLE_TYPE_CUSTOM : role.getRoleType());
            role.setStatus(STATUS_ENABLED);
            checkNameConflict(role);
            Role saved = roleDao.save(role);
            logAudit(user, "create", saved.getId(), null);
            return saved;
        }

        // 更新：预置角色保护
        Role existing = roleDao.findById(role.getId());
        if (existing == null || existing.getStatus() == STATUS_DELETED) {
            throw new ThingsboardException("Role not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        checkRoleReadable(user, existing);
        if (existing.getRoleType() == ROLE_TYPE_PRESET) {
            // 预置角色仅允许修改名称/描述/启停状态，基础 Authority 与归属禁止变更
            existing.setName(role.getName());
            existing.setDescription(role.getDescription());
            existing.setStatus(role.getStatus() == 0 ? 0 : STATUS_ENABLED);
            Role saved = roleDao.save(existing);
            logAudit(user, "updatePreset", existing.getId(), existing.getTenantId());
            rbacService.evictRole(existing.getId().getId());
            return saved;
        }

        // 自定义角色：归属与基础 Authority 禁止变更（避免越权构造）
        role.setTenantId(existing.getTenantId());
        role.setRoleType(existing.getRoleType());
        role.setBaseAuthority(existing.getBaseAuthority());
        checkNameConflict(role);
        Role saved = roleDao.save(role);
        logAudit(user, "update", saved.getId(), saved.getTenantId());
        rbacService.evictRole(saved.getId().getId());
        return saved;
    }

    public void deleteRole(SecurityUser user, RoleId roleId) throws ThingsboardException {
        Role existing = roleDao.findById(roleId);
        if (existing == null || existing.getStatus() == STATUS_DELETED) {
            throw new ThingsboardException("Role not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        checkRoleReadable(user, existing);
        if (existing.getRoleType() == ROLE_TYPE_PRESET) {
            throw new ThingsboardException("Preset roles cannot be deleted!", ThingsboardErrorCode.PERMISSION_DENIED);
        }
        // 逻辑删除
        existing.setStatus(STATUS_DELETED);
        roleDao.save(existing);
        // 清理关联
        rolePermissionDao.replaceAll(roleId.getId(), List.of());
        roleMenuDao.replaceAll(roleId.getId(), List.of());
        userRoleDao.removeByRoleId(roleId.getId());
        rbacService.evictRole(roleId.getId());
        logAudit(user, "delete", roleId, existing.getTenantId());
    }

    // ==================== 角色权限矩阵 ====================

    public List<RolePermission> getRolePermissions(RoleId roleId) {
        return rolePermissionDao.findByRoleId(roleId.getId());
    }

    public void saveRolePermissions(SecurityUser user, RoleId roleId, List<RolePermission> permissions) throws ThingsboardException {
        Role role = getRoleById(user, roleId);
        if (role.getRoleType() == ROLE_TYPE_PRESET) {
            throw new ThingsboardException("Preset role permissions are read-only!", ThingsboardErrorCode.PERMISSION_DENIED);
        }
        for (RolePermission permission : permissions) {
            validatePermission(permission);
        }
        rolePermissionDao.replaceAll(roleId.getId(), permissions);
        rbacService.evictRole(roleId.getId());
        logAudit(user, "savePermissions", roleId, role.getTenantId());
    }

    // ==================== 角色菜单分配 ====================

    public List<UUID> getRoleMenus(RoleId roleId) {
        return roleMenuDao.findMenuIdsByRoleId(roleId.getId());
    }

    public void saveRoleMenus(SecurityUser user, RoleId roleId, List<UUID> menuIds) throws ThingsboardException {
        Role role = getRoleById(user, roleId);
        if (role.getRoleType() == ROLE_TYPE_PRESET) {
            throw new ThingsboardException("Preset role menus are read-only!", ThingsboardErrorCode.PERMISSION_DENIED);
        }
        roleMenuDao.replaceAll(roleId.getId(), menuIds);
        rbacService.evictRole(roleId.getId());
        logAudit(user, "saveMenus", roleId, role.getTenantId());
    }

    // ==================== 用户-角色绑定 ====================

    public List<Role> getUserRoles(SecurityUser caller, UserId userId) throws ThingsboardException {
        checkTargetUserReadable(caller, userId);
        List<Role> result = new ArrayList<>();
        for (UserRole binding : userRoleDao.findByUserId(userId.getId())) {
            Role role = roleDao.findById(new RoleId(binding.getRoleId()));
            if (role != null && role.getStatus() != STATUS_DELETED) {
                result.add(role);
            }
        }
        return result;
    }

    public void setUserRoles(SecurityUser caller, UserId userId, List<RoleId> roleIds) throws ThingsboardException {
        checkTargetUserReadable(caller, userId);
        Set<UUID> validated = new HashSet<>();
        for (RoleId roleId : roleIds) {
            Role role = roleDao.findById(roleId);
            if (role == null || role.getStatus() != STATUS_ENABLED) {
                throw new ThingsboardException("Role not found or disabled: " + roleId, ThingsboardErrorCode.ITEM_NOT_FOUND);
            }
            checkRoleReadable(caller, role);
            validated.add(roleId.getId());
        }
        userRoleDao.replaceAllByUserId(userId.getId(), List.copyOf(validated));
        rbacService.evictUser(userId.getId());
        logAudit(caller, "setUserRoles", userId, caller.getTenantId());
    }

    // ==================== 菜单目录 ====================

    public List<MenuInfo> getAllMenus() {
        return menuDao.findAll().stream()
                .filter(m -> m.getStatus() != STATUS_DELETED)
                .toList();
    }

    public MenuInfo updateMenuStatus(UUID menuId, int status) throws ThingsboardException {
        if (status != 0 && status != 1) {
            throw new ThingsboardException("Menu status must be 0 or 1", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        MenuInfo menu = menuDao.findById(menuId);
        if (menu == null || menu.getStatus() == STATUS_DELETED) {
            throw new ThingsboardException("Menu not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        menu.setStatus(status);
        return menuDao.save(menu);
    }

    public MenuInfo saveMenu(MenuInfo menuInfo) throws ThingsboardException {
        if (menuInfo.getMenuId() == null || menuInfo.getMenuId().isBlank()) {
            throw new ThingsboardException("Menu id must not be empty!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (menuInfo.getName() == null || menuInfo.getName().isBlank()) {
            throw new ThingsboardException("Menu name must not be empty!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        MenuInfo existing = menuDao.findByMenuId(menuInfo.getMenuId());
        if (existing != null && (menuInfo.getId() == null || !menuInfo.getId().equals(existing.getId()))) {
            throw new ThingsboardException("Menu id already exists: " + menuInfo.getMenuId(), ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (menuInfo.getParentId() != null && menuDao.findById(menuInfo.getParentId()) == null) {
            throw new ThingsboardException("Parent menu not found!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (menuInfo.getId() == null) {
            menuInfo.setStatus(STATUS_ENABLED);
        }
        return menuDao.save(menuInfo);
    }

    public void deleteMenu(UUID menuId) throws ThingsboardException {
        MenuInfo menu = menuDao.findById(menuId);
        if (menu == null || menu.getStatus() == STATUS_DELETED) {
            throw new ThingsboardException("Menu not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        // 逻辑删除（关联 role_menu 保留，下发时按 status 过滤）
        menu.setStatus(STATUS_DELETED);
        menuDao.save(menu);
    }

    /**
     * 当前用户可见菜单（角色菜单并集 + 自动补齐父级目录）。
     * SYS_ADMIN 不参与角色管控，直接下发全部启用菜单（顺序由 tb_menu.sort_order 控制，菜单管理页拖拽即时生效）。
     * 其他用户未绑定任何角色时返回空列表，前端回落默认菜单分配。
     */
    public List<MenuInfo> getUserMenus(SecurityUser user) {
        if (user.getAuthority() == Authority.SYS_ADMIN) {
            return menuDao.findAll().stream()
                    .filter(m -> m.getStatus() == STATUS_ENABLED)
                    .sorted(java.util.Comparator.comparingInt(MenuInfo::getSortOrder))
                    .toList();
        }
        Set<UUID> granted = rbacService.getUserMenuIds(user);
        if (granted == null || granted.isEmpty()) {
            return List.of();
        }
        List<MenuInfo> all = menuDao.findAll();
        Set<UUID> visible = new HashSet<>();
        for (MenuInfo menu : all) {
            if (menu.getStatus() != STATUS_ENABLED || !granted.contains(menu.getId())) {
                continue;
            }
            visible.add(menu.getId());
            // 自动补齐父级目录（无论目录是否被直接授予）
            UUID current = menu.getParentId();
            while (current != null) {
                visible.add(current);
                UUID parentToFind = current;
                current = all.stream()
                        .filter(m -> m.getId().equals(parentToFind))
                        .findFirst()
                        .map(MenuInfo::getParentId)
                        .orElse(null);
            }
        }
        return all.stream()
                .filter(m -> m.getStatus() == STATUS_ENABLED && visible.contains(m.getId()))
                .toList();
    }

    // ==================== 内部方法 ====================

    private void checkRoleReadable(SecurityUser user, Role role) throws ThingsboardException {
        if (user.getAuthority() == Authority.SYS_ADMIN) {
            return;
        }
        if (user.getAuthority() != Authority.TENANT_ADMIN) {
            permissionDenied();
        }
        TenantId roleTenant = role.getTenantId();
        if (roleTenant != null && !roleTenant.equals(user.getTenantId())) {
            permissionDenied();
        }
        // tenant_id 为空的预置角色对所有租户可读（用于分配），可读但不可改
    }

    private void checkTargetUserReadable(SecurityUser caller, UserId userId) throws ThingsboardException {
        org.thingsboard.server.common.data.User targetUser = userService.findUserById(caller.getTenantId(), userId);
        if (targetUser == null) {
            throw new ThingsboardException("User not found!", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        if (targetUser.getAuthority() == Authority.SYS_ADMIN) {
            throw new ThingsboardException("Cannot assign roles to SYS_ADMIN user!", ThingsboardErrorCode.PERMISSION_DENIED);
        }
        if (caller.getAuthority() == Authority.SYS_ADMIN) {
            return;
        }
        if (caller.getAuthority() != Authority.TENANT_ADMIN) {
            permissionDenied();
        }
        if (targetUser.getTenantId() == null || !targetUser.getTenantId().equals(caller.getTenantId())) {
            permissionDenied();
        }
    }

    private void checkNameConflict(Role role) throws ThingsboardException {
        if (roleDao.countByName(role.getTenantId(), role.getName()) > 0) {
            throw new ThingsboardException("Role name already exists: " + role.getName(), ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
    }

    private void validatePermission(RolePermission permission) throws ThingsboardException {
        if (permission.getResource() == null || permission.getOperation() == null) {
            throw new ThingsboardException("Permission resource and operation must not be empty!", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        try {
            Resource.valueOf(permission.getResource());
        } catch (IllegalArgumentException e) {
            throw new ThingsboardException("Unknown resource: " + permission.getResource(), ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        try {
            Operation.valueOf(permission.getOperation());
        } catch (IllegalArgumentException e) {
            throw new ThingsboardException("Unknown operation: " + permission.getOperation(), ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
    }

    private PageData<Role> paginate(List<Role> list, PageLink pageLink) {
        int total = list.size();
        int pageSize = pageLink.getPageSize();
        int start = Math.min(pageLink.getPage() * pageSize, total);
        int end = Math.min(start + pageSize, total);
        List<Role> page = list.subList(start, end);
        int totalPages = pageSize == 0 ? 0 : (int) Math.ceil((double) total / pageSize);
        return new PageData<>(page, totalPages, total, end < total);
    }

    private void permissionDenied() throws ThingsboardException {
        throw new ThingsboardException("You don't have permission to perform this operation!", ThingsboardErrorCode.PERMISSION_DENIED);
    }

    private void logAudit(SecurityUser user, String action, Object target, TenantId tenantId) {
        log.info("RBAC [{}] user={} target={} tenant={}", action, user.getId(), target, tenantId != null ? tenantId : "SYSTEM");
    }

}
