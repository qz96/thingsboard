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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.thingsboard.server.common.data.id.RoleId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.rbac.Role;
import org.thingsboard.server.common.data.rbac.RolePermission;
import org.thingsboard.server.common.data.rbac.UserRole;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.dao.rbac.RoleDao;
import org.thingsboard.server.dao.rbac.RoleMenuDao;
import org.thingsboard.server.dao.rbac.RolePermissionDao;
import org.thingsboard.server.dao.rbac.UserRoleDao;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.security.permission.Resource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * RBAC 用户权限解析单元测试：角色过滤（启用/Authority匹配）、权限并集、ALL 语义、菜单并集、缓存驱逐
 */
@ExtendWith(MockitoExtension.class)
class DefaultRbacServiceTest {

    @Mock
    private RoleDao roleDao;
    @Mock
    private UserRoleDao userRoleDao;
    @Mock
    private RolePermissionDao rolePermissionDao;
    @Mock
    private RoleMenuDao roleMenuDao;

    private DefaultRbacService rbacService;

    private final TenantId tenantId = new TenantId(UUID.randomUUID());
    private final UserId userId = new UserId(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        rbacService = new DefaultRbacService(roleDao, userRoleDao, rolePermissionDao, roleMenuDao);
    }

    private SecurityUser user(Authority authority) {
        SecurityUser user = new SecurityUser(userId);
        user.setTenantId(tenantId);
        user.setAuthority(authority);
        return user;
    }

    private Role role(UUID roleId, Authority baseAuthority, int status) {
        Role role = new Role();
        role.setId(new RoleId(roleId));
        role.setTenantId(tenantId);
        role.setName("role-" + roleId);
        role.setBaseAuthority(baseAuthority);
        role.setStatus(status);
        return role;
    }

    @Test
    void testNoRoles_ReturnsNullOperations() {
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of());

        assertThat(rbacService.getUserOperations(user(Authority.TENANT_ADMIN))).isNull();
        // 未绑定角色时 isOperationGranted 恒放行（回落原矩阵）
        assertThat(rbacService.isOperationGranted(user(Authority.TENANT_ADMIN), Resource.DEVICE, Operation.CREATE)).isTrue();
        assertThat(rbacService.getUserMenuIds(user(Authority.TENANT_ADMIN))).isNull();
    }

    @Test
    void testSingleRole_OperationsResolved() {
        UUID roleId = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        when(roleDao.findById(new RoleId(roleId))).thenReturn(role(roleId, Authority.TENANT_ADMIN, 1));
        when(rolePermissionDao.findByRoleId(roleId)).thenReturn(List.of(
                new RolePermission("DEVICE", "READ"),
                new RolePermission("DEVICE", "READ_TELEMETRY")));
        when(roleMenuDao.findMenuIdsByRoleId(roleId)).thenReturn(List.of());

        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.READ)).isTrue();
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.READ_TELEMETRY)).isTrue();
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.WRITE)).isFalse();
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.ASSET, Operation.READ)).isFalse();
    }

    @Test
    void testAllOperationSemantics() {
        UUID roleId = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        when(roleDao.findById(new RoleId(roleId))).thenReturn(role(roleId, Authority.TENANT_ADMIN, 1));
        when(rolePermissionDao.findByRoleId(roleId)).thenReturn(List.of(new RolePermission("DEVICE", "ALL")));

        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.CREATE)).isTrue();
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.DELETE)).isTrue();
    }

    @Test
    void testMultipleRoles_UnionOfOperations() {
        UUID roleA = UUID.randomUUID();
        UUID roleB = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(
                new UserRole(userId.getId(), roleA), new UserRole(userId.getId(), roleB)));
        lenient().when(roleDao.findById(new RoleId(roleA))).thenReturn(role(roleA, Authority.TENANT_ADMIN, 1));
        lenient().when(roleDao.findById(new RoleId(roleB))).thenReturn(role(roleB, Authority.TENANT_ADMIN, 1));
        when(rolePermissionDao.findByRoleId(roleA)).thenReturn(List.of(new RolePermission("DEVICE", "READ")));
        when(rolePermissionDao.findByRoleId(roleB)).thenReturn(List.of(new RolePermission("DEVICE", "WRITE")));

        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.READ)).isTrue();
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.WRITE)).isTrue();
    }

    @Test
    void testDisabledRoleFiltered() {
        UUID roleId = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        // 停用角色（status=0）不生效 → 用户视为未绑定角色
        when(roleDao.findById(new RoleId(roleId))).thenReturn(role(roleId, Authority.TENANT_ADMIN, 0));

        assertThat(rbacService.getUserOperations(user(Authority.TENANT_ADMIN))).isNull();
    }

    @Test
    void testAuthorityMismatchFiltered() {
        UUID roleId = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        // 角色归属 TENANT_VIEWER，用户是 TENANT_ADMIN → 不生效
        when(roleDao.findById(new RoleId(roleId))).thenReturn(role(roleId, Authority.TENANT_VIEWER, 1));

        assertThat(rbacService.getUserOperations(user(Authority.TENANT_ADMIN))).isNull();
    }

    @Test
    void testMenuIdsUnion() {
        UUID roleA = UUID.randomUUID();
        UUID roleB = UUID.randomUUID();
        UUID menu1 = UUID.randomUUID();
        UUID menu2 = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(
                new UserRole(userId.getId(), roleA), new UserRole(userId.getId(), roleB)));
        lenient().when(roleDao.findById(new RoleId(roleA))).thenReturn(role(roleA, Authority.TENANT_ADMIN, 1));
        lenient().when(roleDao.findById(new RoleId(roleB))).thenReturn(role(roleB, Authority.TENANT_ADMIN, 1));
        lenient().when(rolePermissionDao.findByRoleId(roleA)).thenReturn(List.of());
        lenient().when(rolePermissionDao.findByRoleId(roleB)).thenReturn(List.of());
        when(roleMenuDao.findMenuIdsByRoleId(roleA)).thenReturn(List.of(menu1));
        when(roleMenuDao.findMenuIdsByRoleId(roleB)).thenReturn(List.of(menu1, menu2));

        assertThat(rbacService.getUserMenuIds(user(Authority.TENANT_ADMIN))).containsExactlyInAnyOrder(menu1, menu2);
    }

    @Test
    void testEvictUserForcesReload() {
        UUID roleId = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        when(roleDao.findById(new RoleId(roleId))).thenReturn(role(roleId, Authority.TENANT_ADMIN, 1));
        when(rolePermissionDao.findByRoleId(roleId))
                .thenReturn(List.of(new RolePermission("DEVICE", "READ")))
                .thenReturn(List.of(new RolePermission("DEVICE", "READ"), new RolePermission("DEVICE", "WRITE")));

        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.WRITE)).isFalse();

        rbacService.evictUser(userId.getId());

        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.WRITE)).isTrue();
    }

    @Test
    void testEvictRoleEvictsBoundUsers() {
        UUID roleId = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        when(userRoleDao.findByRoleId(roleId)).thenReturn(List.of(new UserRole(userId.getId(), roleId)));
        when(roleDao.findById(any())).thenReturn(role(roleId, Authority.TENANT_ADMIN, 1));
        when(rolePermissionDao.findByRoleId(roleId))
                .thenReturn(List.of(new RolePermission("DEVICE", "READ")))
                .thenReturn(List.of(new RolePermission("DEVICE", "READ"), new RolePermission("DEVICE", "WRITE")));

        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.WRITE)).isFalse();

        rbacService.evictRole(roleId);

        assertThat(rbacService.isOperationGranted(tenantAdmin, Resource.DEVICE, Operation.WRITE)).isTrue();
    }

    @Test
    void testUserRoleCount() {
        UUID roleA = UUID.randomUUID();
        UUID roleB = UUID.randomUUID();
        when(userRoleDao.findByUserId(userId.getId())).thenReturn(List.of(
                new UserRole(userId.getId(), roleA), new UserRole(userId.getId(), roleB)));
        lenient().when(roleDao.findById(new RoleId(roleA))).thenReturn(role(roleA, Authority.TENANT_ADMIN, 1));
        lenient().when(roleDao.findById(new RoleId(roleB))).thenReturn(role(roleB, Authority.TENANT_ADMIN, 0));

        assertThat(rbacService.getUserRoleCount(userId.getId(), Authority.TENANT_ADMIN)).isEqualTo(1);
    }

}
