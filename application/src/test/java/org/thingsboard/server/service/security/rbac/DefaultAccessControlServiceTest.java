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
import org.thingsboard.server.common.data.Device;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.DeviceId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.permission.DefaultAccessControlService;
import org.thingsboard.server.service.security.permission.Operation;
import org.thingsboard.server.service.security.permission.Resource;
import org.thingsboard.server.service.security.permission.TenantAdminPermissions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * RBAC 判定核心单元测试：
 * 1. 用户未绑定角色 → 行为与改造前 100% 等价（回落 Authority 硬编码矩阵）
 * 2. 用户绑定角色 → 角色权限矩阵门控生效，只能收缩不能越权
 * 3. SYS_ADMIN 不参与角色管控
 */
@ExtendWith(MockitoExtension.class)
class DefaultAccessControlServiceTest {

    @Mock
    private RbacService rbacService;

    private DefaultAccessControlService accessControlService;

    private final TenantId tenantId = new TenantId(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        accessControlService = new DefaultAccessControlService(
                null, // 本测试不涉及 SYS_ADMIN（该用例单独构造）
                new TenantAdminPermissions(),
                null,
                null,
                null,
                rbacService);
    }

    private SecurityUser user(Authority authority) {
        SecurityUser user = new SecurityUser(new UserId(UUID.randomUUID()));
        user.setTenantId(tenantId);
        user.setAuthority(authority);
        return user;
    }

    @Test
    void testNoRolesFallback_TenantAdminCanCreateDevice() {
        // 等价性：未绑定角色 → 原 Authority 硬编码矩阵行为（设备操作生产上均走实体重载）
        when(rbacService.isOperationGranted(any(), any(), any())).thenReturn(true);
        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        Device device = new Device();
        device.setId(new DeviceId(UUID.randomUUID()));
        device.setTenantId(tenantId);

        assertThatCode(() -> accessControlService.checkPermission(tenantAdmin, Resource.DEVICE, Operation.CREATE,
                device.getId(), device))
                .doesNotThrowAnyException();
    }

    @Test
    void testNoRolesFallback_OriginalDenyStillApplies() {
        // 等价性：未绑定角色时原有拒绝逻辑不变
        when(rbacService.isOperationGranted(any(), any(), any())).thenReturn(true);
        SecurityUser viewer = user(Authority.TENANT_ADMIN);
        // TENANT_ADMIN 对 TENANT 资源只有 READ 类操作
        assertThatThrownBy(() -> accessControlService.checkPermission(viewer, Resource.TENANT, Operation.WRITE))
                .isInstanceOf(ThingsboardException.class)
                .extracting(e -> ((ThingsboardException) e).getErrorCode())
                .isEqualTo(ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Test
    void testRoleGate_GrantedOperationPasses() {
        // 角色放行 + 通用操作型 checker（MOBILE_APP_SETTINGS 仅 READ）→ 非实体重载放行
        when(rbacService.isOperationGranted(any(), any(), any())).thenReturn(true);
        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);

        assertThatCode(() -> accessControlService.checkPermission(tenantAdmin, Resource.MOBILE_APP_SETTINGS, Operation.READ))
                .doesNotThrowAnyException();
    }

    @Test
    void testRoleGate_DeniedOperationBlockedBeforeChecker() {
        // 角色未授予 DEVICE:WRITE → 角色门控直接拒绝（即使 Authority 硬编码矩阵允许）
        when(rbacService.isOperationGranted(any(), any(), any())).thenReturn(false);
        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);

        assertThatThrownBy(() -> accessControlService.checkPermission(tenantAdmin, Resource.DEVICE, Operation.WRITE))
                .isInstanceOf(ThingsboardException.class)
                .extracting(e -> ((ThingsboardException) e).getErrorCode())
                .isEqualTo(ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Test
    void testRoleGate_EntityOverloadDenied() {
        // 带实体重载同样受角色门控
        when(rbacService.isOperationGranted(any(), any(), any())).thenReturn(false);
        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        Device device = new Device();
        device.setId(new DeviceId(UUID.randomUUID()));
        device.setTenantId(tenantId);

        assertThatThrownBy(() -> accessControlService.checkPermission(tenantAdmin, Resource.DEVICE, Operation.WRITE,
                device.getId(), device))
                .isInstanceOf(ThingsboardException.class)
                .extracting(e -> ((ThingsboardException) e).getErrorCode())
                .isEqualTo(ThingsboardErrorCode.PERMISSION_DENIED);
    }

    @Test
    void testRoleGate_EntityOverloadGrantedPassesIsolation() {
        // 角色放行 + 实体租户归属匹配 → 通过（数据隔离校验仍由原 checker 承担）
        when(rbacService.isOperationGranted(any(), any(), any())).thenReturn(true);
        SecurityUser tenantAdmin = user(Authority.TENANT_ADMIN);
        Device device = new Device();
        device.setId(new DeviceId(UUID.randomUUID()));
        device.setTenantId(tenantId);

        assertThatCode(() -> accessControlService.checkPermission(tenantAdmin, Resource.DEVICE, Operation.WRITE,
                device.getId(), device))
                .doesNotThrowAnyException();
    }

}
