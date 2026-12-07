// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
package org.thingsboard.server.service.security.permission;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.HasTenantId;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.EntityId;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.service.security.model.SecurityUser;
import org.thingsboard.server.service.security.rbac.RbacService;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

@Service
@Slf4j
public class DefaultAccessControlService implements AccessControlService {

    private static final String YOU_DON_T_HAVE_PERMISSION_TO_PERFORM_THIS_OPERATION = "You don't have permission to perform this operation!";

    private final Map<Authority, Permissions> authorityPermissions = new HashMap<>();

    private final RbacService rbacService;

    public DefaultAccessControlService(SysAdminPermissions sysAdminPermissions,
                                       TenantAdminPermissions tenantAdminPermissions,
                                       CustomerUserPermissions customerUserPermissions,
                                       MfaConfigurationPermissions mfaConfigurationPermissions,
                                       @Qualifier("tenantViewerPermissions") Permissions tenantViewerPermissions,
                                       RbacService rbacService) {
        authorityPermissions.put(Authority.SYS_ADMIN, sysAdminPermissions);
        authorityPermissions.put(Authority.TENANT_ADMIN, tenantAdminPermissions);
        authorityPermissions.put(Authority.CUSTOMER_USER, customerUserPermissions);
        authorityPermissions.put(Authority.MFA_CONFIGURATION_TOKEN, mfaConfigurationPermissions);
        authorityPermissions.put(Authority.TENANT_VIEWER, tenantViewerPermissions);
        this.rbacService = rbacService;
    }

    @Override
    public void checkPermission(SecurityUser user, Resource resource, Operation operation) throws ThingsboardException {
        // RBAC 角色门控：绑定了角色的用户以角色权限矩阵为准（只能在 Authority 基线内收缩）；
        // 未绑定角色/SYS_ADMIN 时恒放行，由下方原 checker 判定（行为与改造前 100% 等价）
        if (user.getAuthority() != Authority.SYS_ADMIN && !rbacService.isOperationGranted(user, resource, operation)) {
            permissionDenied();
        }
        PermissionChecker permissionChecker = getPermissionChecker(user.getAuthority(), resource);
        if (!permissionChecker.hasPermission(user, operation)) {
            permissionDenied();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean hasPermission(SecurityUser user, Resource resource, Operation operation) throws ThingsboardException {
        var permissionChecker = getPermissionChecker(user.getAuthority(), resource);
        return permissionChecker.hasPermission(user, operation);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <I extends EntityId, T extends HasTenantId> void checkPermission(SecurityUser user, Resource resource,
                                                                            Operation operation, I entityId, T entity) throws ThingsboardException {
        // RBAC 角色门控（同上）；实体级数据隔离校验仍由下方原 checker 承担
        if (user.getAuthority() != Authority.SYS_ADMIN && !rbacService.isOperationGranted(user, resource, operation)) {
            permissionDenied();
        }
        PermissionChecker permissionChecker = getPermissionChecker(user.getAuthority(), resource);
        if (!permissionChecker.hasPermission(user, operation, entityId, entity)) {
            permissionDenied();
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <I extends EntityId, T extends HasTenantId> boolean hasPermission(SecurityUser user, Resource resource, Operation operation, I entityId, T entity) throws ThingsboardException {
        var permissionChecker = getPermissionChecker(user.getAuthority(), resource);
        return permissionChecker.hasPermission(user, operation, entityId, entity);
    }

    private PermissionChecker getPermissionChecker(Authority authority, Resource resource) throws ThingsboardException {
        Permissions permissions = authorityPermissions.get(authority);
        if (permissions == null) {
            permissionDenied();
        }
        Optional<PermissionChecker> permissionChecker = permissions.getPermissionChecker(resource);
        if (permissionChecker.isEmpty()) {
            permissionDenied();
        }
        return permissionChecker.get();
    }

    private void permissionDenied() throws ThingsboardException {
        throw new ThingsboardException(YOU_DON_T_HAVE_PERMISSION_TO_PERFORM_THIS_OPERATION,
                ThingsboardErrorCode.PERMISSION_DENIED);
    }

}
