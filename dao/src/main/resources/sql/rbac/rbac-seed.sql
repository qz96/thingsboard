--
-- RBAC 种子数据（幂等，可重复执行）
-- 内容：菜单目录（从 ui-ngx menuSectionMap 搬迁）+ 4 个系统预置角色
--      （权限矩阵从 SysAdminPermissions/TenantAdminPermissions/TenantViewerPermissions/CustomerUserPermissions 搬迁）
-- 说明：
--   1. 菜单 id 使用固定 UUID（20000000-0000-0000-0000-0000000000NN），便于角色-菜单关联引用；
--   2. 预置角色 id 使用固定 UUID（10000000-0000-0000-0000-0000000000NN）；
--   3. 实体级数据隔离逻辑（tenantId 归属校验等）保留在后端 checker 代码中，不随矩阵搬迁。
--

-- ============ 菜单目录 ============
DO $$
BEGIN
    INSERT INTO tb_menu (id, created_time, menu_id, parent_id, name, path, icon, menu_type, sort_order, status) VALUES
        ('20000000-0000-0000-0000-000000000001', (extract(epoch from now()) * 1000)::bigint, 'home', NULL, 'home.home', '/home', 'home', 2, 1, 1),
        ('20000000-0000-0000-0000-000000000002', (extract(epoch from now()) * 1000)::bigint, 'tenants', NULL, 'tenant.tenants', '/tenants', 'supervisor_account', 2, 2, 1),
        ('20000000-0000-0000-0000-000000000003', (extract(epoch from now()) * 1000)::bigint, 'tenant_profiles', NULL, 'tenant-profile.tenant-profiles', '/tenantProfiles', 'mdi:alpha-t-box', 2, 3, 1),
        ('20000000-0000-0000-0000-000000000004', (extract(epoch from now()) * 1000)::bigint, 'resources', NULL, 'admin.resources', '/resources', 'folder', 1, 4, 1),
        ('20000000-0000-0000-0000-000000000005', (extract(epoch from now()) * 1000)::bigint, 'widget_library', '20000000-0000-0000-0000-000000000004', 'widget.widget-library', '/resources/widgets-library', 'now_widgets', 2, 5, 1),
        ('20000000-0000-0000-0000-000000000006', (extract(epoch from now()) * 1000)::bigint, 'widget_types', '20000000-0000-0000-0000-000000000005', 'widget.widgets', '/resources/widgets-library/widget-types', 'now_widgets', 2, 6, 1),
        ('20000000-0000-0000-0000-000000000007', (extract(epoch from now()) * 1000)::bigint, 'widgets_bundles', '20000000-0000-0000-0000-000000000005', 'widgets-bundle.widgets-bundles', '/resources/widgets-library/widgets-bundles', 'now_widgets', 2, 7, 1),
        ('20000000-0000-0000-0000-000000000008', (extract(epoch from now()) * 1000)::bigint, 'images', '20000000-0000-0000-0000-000000000004', 'image.gallery', '/resources/images', 'filter', 2, 8, 1),
        ('20000000-0000-0000-0000-000000000009', (extract(epoch from now()) * 1000)::bigint, 'scada_symbols', '20000000-0000-0000-0000-000000000004', 'scada.symbols', '/resources/scada-symbols', 'view_in_ar', 2, 9, 1),
        ('20000000-0000-0000-0000-000000000010', (extract(epoch from now()) * 1000)::bigint, 'resources_library', '20000000-0000-0000-0000-000000000004', 'resource.resources-library', '/resources/resources-library', 'mdi:rhombus-split', 2, 10, 1),
        ('20000000-0000-0000-0000-000000000011', (extract(epoch from now()) * 1000)::bigint, 'javascript_library', '20000000-0000-0000-0000-000000000004', 'javascript.javascript-library', '/resources/javascript-library', 'mdi:language-javascript', 2, 11, 1),
        ('20000000-0000-0000-0000-000000000012', (extract(epoch from now()) * 1000)::bigint, 'notifications_center', NULL, 'notification.notification-center', '/notification', 'mdi:message-badge', 2, 12, 1),
        ('20000000-0000-0000-0000-000000000013', (extract(epoch from now()) * 1000)::bigint, 'notification_inbox', '20000000-0000-0000-0000-000000000012', 'notification.inbox', '/notification/inbox', 'inbox', 2, 13, 1),
        ('20000000-0000-0000-0000-000000000014', (extract(epoch from now()) * 1000)::bigint, 'notification_sent', '20000000-0000-0000-0000-000000000012', 'notification.sent', '/notification/sent', 'outbox', 2, 14, 1),
        ('20000000-0000-0000-0000-000000000015', (extract(epoch from now()) * 1000)::bigint, 'notification_recipients', '20000000-0000-0000-0000-000000000012', 'notification.recipients', '/notification/recipients', 'contacts', 2, 15, 1),
        ('20000000-0000-0000-0000-000000000016', (extract(epoch from now()) * 1000)::bigint, 'notification_templates', '20000000-0000-0000-0000-000000000012', 'notification.templates', '/notification/templates', 'mdi:message-draw', 2, 16, 1),
        ('20000000-0000-0000-0000-000000000017', (extract(epoch from now()) * 1000)::bigint, 'notification_rules', '20000000-0000-0000-0000-000000000012', 'notification.rules', '/notification/rules', 'mdi:message-cog', 2, 17, 1),
        ('20000000-0000-0000-0000-000000000018', (extract(epoch from now()) * 1000)::bigint, 'ai_models', NULL, 'ai-models.ai-models', '/settings/ai-models', 'auto_awesome', 2, 18, 1),
        ('20000000-0000-0000-0000-000000000019', (extract(epoch from now()) * 1000)::bigint, 'mobile_center', NULL, 'mobile.mobile-center', '/mobile-center', 'smartphone', 2, 19, 1),
        ('20000000-0000-0000-0000-000000000020', (extract(epoch from now()) * 1000)::bigint, 'mobile_apps', '20000000-0000-0000-0000-000000000019', 'mobile.applications', '/mobile-center/applications', 'list', 2, 20, 1),
        ('20000000-0000-0000-0000-000000000021', (extract(epoch from now()) * 1000)::bigint, 'mobile_bundles', '20000000-0000-0000-0000-000000000019', 'mobile.bundles', '/mobile-center/bundles', 'mdi:package', 2, 21, 1),
        ('20000000-0000-0000-0000-000000000022', (extract(epoch from now()) * 1000)::bigint, 'mobile_qr_code_widget', '20000000-0000-0000-0000-000000000019', 'mobile.qr-code-widget', '/mobile-center/qr-code-widget', 'qr_code', 2, 22, 1),
        ('20000000-0000-0000-0000-000000000023', (extract(epoch from now()) * 1000)::bigint, 'android_apps', NULL, 'androidapp.apps', '/android-apps', 'android', 2, 23, 1),
        ('20000000-0000-0000-0000-000000000024', (extract(epoch from now()) * 1000)::bigint, 'android_app_displays', NULL, 'androidapp.displays', '/mobile-downloads', 'qr_code', 2, 24, 1),
        ('20000000-0000-0000-0000-000000000025', (extract(epoch from now()) * 1000)::bigint, 'region_users', NULL, 'region-user.title', '/region-users/admins', 'supervisor_account', 1, 25, 1),
        ('20000000-0000-0000-0000-000000000026', (extract(epoch from now()) * 1000)::bigint, 'region_admins', '20000000-0000-0000-0000-000000000025', 'region-admin.title', '/region-users/admins', NULL, 2, 26, 1),
        ('20000000-0000-0000-0000-000000000027', (extract(epoch from now()) * 1000)::bigint, 'region_viewers', '20000000-0000-0000-0000-000000000025', 'region-viewer.title', '/region-viewers', NULL, 2, 27, 1),
        ('20000000-0000-0000-0000-000000000028', (extract(epoch from now()) * 1000)::bigint, 'platform_devices', NULL, 'platform.platform-devices', '/platform-devices', 'devices', 2, 28, 1),
        ('20000000-0000-0000-0000-000000000029', (extract(epoch from now()) * 1000)::bigint, 'settings', NULL, 'admin.settings', '/settings', 'settings', 2, 29, 1),
        ('20000000-0000-0000-0000-000000000030', (extract(epoch from now()) * 1000)::bigint, 'general', '20000000-0000-0000-0000-000000000029', 'admin.general', '/settings/general', 'settings_applications', 2, 30, 1),
        ('20000000-0000-0000-0000-000000000031', (extract(epoch from now()) * 1000)::bigint, 'mail_server', '20000000-0000-0000-0000-000000000029', 'admin.outgoing-mail', '/settings/outgoing-mail', 'mail', 2, 31, 1),
        ('20000000-0000-0000-0000-000000000032', (extract(epoch from now()) * 1000)::bigint, 'home_settings', '20000000-0000-0000-0000-000000000029', 'admin.home', '/settings/home', 'settings_applications', 2, 32, 1),
        ('20000000-0000-0000-0000-000000000033', (extract(epoch from now()) * 1000)::bigint, 'notification_settings', '20000000-0000-0000-0000-000000000029', 'admin.notifications', '/settings/notifications', 'mdi:message-badge', 2, 33, 1),
        ('20000000-0000-0000-0000-000000000034', (extract(epoch from now()) * 1000)::bigint, 'repository_settings', '20000000-0000-0000-0000-000000000029', 'admin.repository', '/settings/repository', 'manage_history', 2, 34, 1),
        ('20000000-0000-0000-0000-000000000035', (extract(epoch from now()) * 1000)::bigint, 'auto_commit_settings', '20000000-0000-0000-0000-000000000029', 'admin.auto-commit', '/settings/auto-commit', 'settings_backup_restore', 2, 35, 1),
        ('20000000-0000-0000-0000-000000000036', (extract(epoch from now()) * 1000)::bigint, 'queues', '20000000-0000-0000-0000-000000000029', 'admin.queues', '/settings/queues', 'swap_calls', 2, 36, 1),
        ('20000000-0000-0000-0000-000000000037', (extract(epoch from now()) * 1000)::bigint, 'trendz_settings', '20000000-0000-0000-0000-000000000029', 'admin.trendz', '/settings/trendz', 'trendz-settings', 2, 37, 1),
        ('20000000-0000-0000-0000-000000000038', (extract(epoch from now()) * 1000)::bigint, 'rule_chain_sync', '20000000-0000-0000-0000-000000000029', 'admin.rule-chain-sync', '/settings/rule-chain-sync', 'sync', 2, 38, 1),
        ('20000000-0000-0000-0000-000000000039', (extract(epoch from now()) * 1000)::bigint, 'security_settings', NULL, 'security.security', '/security-settings', 'security', 1, 39, 1),
        ('20000000-0000-0000-0000-000000000040', (extract(epoch from now()) * 1000)::bigint, 'security_settings_general', '20000000-0000-0000-0000-000000000039', 'admin.general', '/security-settings/general', 'settings_applications', 2, 40, 1),
        ('20000000-0000-0000-0000-000000000041', (extract(epoch from now()) * 1000)::bigint, 'two_fa', '20000000-0000-0000-0000-000000000039', 'admin.2fa.2fa', '/security-settings/2fa', 'mdi:two-factor-authentication', 2, 41, 1),
        ('20000000-0000-0000-0000-000000000042', (extract(epoch from now()) * 1000)::bigint, 'oauth2', '20000000-0000-0000-0000-000000000039', 'admin.oauth2.oauth2', '/security-settings/oauth2', 'mdi:shield-account', 2, 42, 1),
        ('20000000-0000-0000-0000-000000000043', (extract(epoch from now()) * 1000)::bigint, 'domains', '20000000-0000-0000-0000-000000000042', 'admin.oauth2.domains', '/security-settings/oauth2/domains', 'domain', 2, 43, 1),
        ('20000000-0000-0000-0000-000000000044', (extract(epoch from now()) * 1000)::bigint, 'clients', '20000000-0000-0000-0000-000000000042', 'admin.oauth2.clients', '/security-settings/oauth2/clients', 'public', 2, 44, 1),
        ('20000000-0000-0000-0000-000000000045', (extract(epoch from now()) * 1000)::bigint, 'audit_log', '20000000-0000-0000-0000-000000000039', 'audit-log.audit-logs', '/security-settings/auditLogs', 'track_changes', 2, 45, 1),
        ('20000000-0000-0000-0000-000000000046', (extract(epoch from now()) * 1000)::bigint, 'alarms', NULL, 'alarm.alarms', '/alarms', 'mdi:alert-outline', 2, 46, 1),
        ('20000000-0000-0000-0000-000000000047', (extract(epoch from now()) * 1000)::bigint, 'dashboards', NULL, 'dashboard.dashboards', '/dashboards', 'dashboards', 2, 47, 1),
        ('20000000-0000-0000-0000-000000000048', (extract(epoch from now()) * 1000)::bigint, 'entities', NULL, 'entity.entities', '/entities', 'category', 1, 48, 1),
        ('20000000-0000-0000-0000-000000000049', (extract(epoch from now()) * 1000)::bigint, 'devices', '20000000-0000-0000-0000-000000000048', 'device.devices', '/entities/devices', 'devices_other', 2, 49, 1),
        ('20000000-0000-0000-0000-000000000050', (extract(epoch from now()) * 1000)::bigint, 'assets', '20000000-0000-0000-0000-000000000048', 'asset.assets', '/entities/assets', 'domain', 2, 50, 1),
        ('20000000-0000-0000-0000-000000000051', (extract(epoch from now()) * 1000)::bigint, 'entity_views', '20000000-0000-0000-0000-000000000048', 'entity-view.entity-views', '/entities/entityViews', 'view_quilt', 2, 51, 1),
        ('20000000-0000-0000-0000-000000000052', (extract(epoch from now()) * 1000)::bigint, 'gateways', '20000000-0000-0000-0000-000000000048', 'gateway.gateways', '/entities/gateways', 'lan', 2, 52, 1),
        ('20000000-0000-0000-0000-000000000053', (extract(epoch from now()) * 1000)::bigint, 'profiles', NULL, 'profiles.profiles', '/profiles', 'badge', 1, 53, 1),
        ('20000000-0000-0000-0000-000000000054', (extract(epoch from now()) * 1000)::bigint, 'device_profiles', '20000000-0000-0000-0000-000000000053', 'device-profile.device-profiles', '/profiles/deviceProfiles', 'mdi:alpha-d-box', 2, 54, 1),
        ('20000000-0000-0000-0000-000000000055', (extract(epoch from now()) * 1000)::bigint, 'asset_profiles', '20000000-0000-0000-0000-000000000053', 'asset-profile.asset-profiles', '/profiles/assetProfiles', 'mdi:alpha-a-box', 2, 55, 1),
        ('20000000-0000-0000-0000-000000000056', (extract(epoch from now()) * 1000)::bigint, 'customers', NULL, 'customer.customers', '/customers', 'supervisor_account', 2, 56, 1),
        ('20000000-0000-0000-0000-000000000057', (extract(epoch from now()) * 1000)::bigint, 'rule_chains', NULL, 'rulechain.rulechains', '/ruleChains', 'settings_ethernet', 2, 57, 1),
        ('20000000-0000-0000-0000-000000000058', (extract(epoch from now()) * 1000)::bigint, 'edge_management', NULL, 'edge.management', '/edgeManagement', 'settings_input_antenna', 1, 58, 1),
        ('20000000-0000-0000-0000-000000000059', (extract(epoch from now()) * 1000)::bigint, 'edges', '20000000-0000-0000-0000-000000000058', 'edge.instances', '/edgeManagement/instances', 'router', 2, 59, 1),
        ('20000000-0000-0000-0000-000000000060', (extract(epoch from now()) * 1000)::bigint, 'edge_instances', '20000000-0000-0000-0000-000000000058', 'edge.edge-instances', '/edgeManagement/instances', 'router', 2, 60, 1),
        ('20000000-0000-0000-0000-000000000061', (extract(epoch from now()) * 1000)::bigint, 'rulechain_templates', '20000000-0000-0000-0000-000000000058', 'edge.rulechain-templates', '/edgeManagement/ruleChains', 'settings_ethernet', 2, 61, 1),
        ('20000000-0000-0000-0000-000000000062', (extract(epoch from now()) * 1000)::bigint, 'features', NULL, 'feature.advanced-features', '/features', 'construction', 1, 62, 1),
        ('20000000-0000-0000-0000-000000000063', (extract(epoch from now()) * 1000)::bigint, 'otaUpdates', '20000000-0000-0000-0000-000000000062', 'ota-update.ota-updates', '/features/otaUpdates', 'memory', 2, 63, 1),
        ('20000000-0000-0000-0000-000000000064', (extract(epoch from now()) * 1000)::bigint, 'version_control', '20000000-0000-0000-0000-000000000062', 'version-control.version-control', '/features/vc', 'history', 2, 64, 1),
        ('20000000-0000-0000-0000-000000000065', (extract(epoch from now()) * 1000)::bigint, 'api_usage', NULL, 'api-usage.api-usage', '/usage', 'insert_chart', 2, 65, 1),
        ('20000000-0000-0000-0000-000000000066', (extract(epoch from now()) * 1000)::bigint, 'role_management', '20000000-0000-0000-0000-000000000039', 'rbac.role-management', '/roles', 'admin_panel_settings', 2, 66, 1),
        ('20000000-0000-0000-0000-000000000067', (extract(epoch from now()) * 1000)::bigint, 'menu_management', '20000000-0000-0000-0000-000000000039', 'rbac.menu-management', '/menus', 'menu', 2, 67, 1)
    ON CONFLICT (menu_id) DO NOTHING;
    RAISE NOTICE '菜单目录种子数据写入完成（已存在记录自动跳过）';
END $$;

-- ============ 系统预置角色 ============
DO $$
BEGIN
    INSERT INTO tb_role (id, created_time, name, description, role_type, base_authority, status) VALUES
        ('10000000-0000-0000-0000-000000000001', (extract(epoch from now()) * 1000)::bigint, '系统管理员', 'SYS_ADMIN 预置角色，权限矩阵由 SysAdminPermissions 搬迁，不可修改', 1, 'SYS_ADMIN', 1),
        ('10000000-0000-0000-0000-000000000002', (extract(epoch from now()) * 1000)::bigint, '租户管理员', 'TENANT_ADMIN 预置角色，权限矩阵由 TenantAdminPermissions 搬迁，不可修改', 1, 'TENANT_ADMIN', 1),
        ('10000000-0000-0000-0000-000000000003', (extract(epoch from now()) * 1000)::bigint, '租户只读用户', 'TENANT_VIEWER 预置角色，权限矩阵由 TenantViewerPermissions 搬迁，不可修改', 1, 'TENANT_VIEWER', 1),
        ('10000000-0000-0000-0000-000000000004', (extract(epoch from now()) * 1000)::bigint, '客户用户', 'CUSTOMER_USER 预置角色，权限矩阵由 CustomerUserPermissions 搬迁，不可修改', 1, 'CUSTOMER_USER', 1)
    ON CONFLICT (id) DO NOTHING;
    RAISE NOTICE '系统预置角色种子数据写入完成（已存在记录自动跳过）';
END $$;

-- ============ 角色-菜单关联（从 defaultUserMenuMap / defaultHomeSectionMap 搬迁） ============
DO $$
BEGIN
    -- 系统管理员
    INSERT INTO tb_role_menu (role_id, menu_id) VALUES
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000001'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000028'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000002'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000003'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000004'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000005'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000006'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000007'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000008'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000009'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000011'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000010'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000012'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000013'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000014'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000015'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000016'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000017'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000019'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000021'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000020'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000022'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000023'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000024'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000029'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000030'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000031'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000033'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000036'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000038'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000039'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000040'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000041'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000042'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000043'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000044'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000066'),
        ('10000000-0000-0000-0000-000000000001', '20000000-0000-0000-0000-000000000067')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 租户管理员
    INSERT INTO tb_role_menu (role_id, menu_id) VALUES
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000001'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000046'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000047'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000048'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000049'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000050'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000051'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000052'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000053'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000054'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000055'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000025'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000026'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000027'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000057'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000058'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000059'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000061'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000062'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000063'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000064'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000004'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000005'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000006'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000007'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000008'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000009'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000011'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000010'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000012'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000013'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000014'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000015'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000016'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000017'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000019'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000021'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000020'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000065'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000029'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000032'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000033'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000034'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000035'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000037'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000018'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000039'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000045'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000042'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000044'),
        ('10000000-0000-0000-0000-000000000002', '20000000-0000-0000-0000-000000000066')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 租户只读用户
    INSERT INTO tb_role_menu (role_id, menu_id) VALUES
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000001'),
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000046'),
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000047'),
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000048'),
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000049'),
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000050'),
        ('10000000-0000-0000-0000-000000000003', '20000000-0000-0000-0000-000000000051')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 客户用户
    INSERT INTO tb_role_menu (role_id, menu_id) VALUES
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000001'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000046'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000047'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000048'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000049'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000050'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000051'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000060'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000012'),
        ('10000000-0000-0000-0000-000000000004', '20000000-0000-0000-0000-000000000013')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    RAISE NOTICE '角色-菜单关联种子数据写入完成（已存在记录自动跳过）';
END $$;

-- ============ 角色-权限矩阵（从 4 个 PermissionChecker 的操作集合搬迁） ============
DO $$
BEGIN
    -- 系统管理员（SysAdminPermissions）
    INSERT INTO tb_role_permission (role_id, resource, operation) VALUES
        ('10000000-0000-0000-0000-000000000001', 'ADMIN_SETTINGS', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'DASHBOARD', 'READ'),
        ('10000000-0000-0000-0000-000000000001', 'TENANT', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'RULE_CHAIN', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'USER', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'WIDGETS_BUNDLE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'WIDGET_TYPE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'OAUTH2_CLIENT', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'MOBILE_APP', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'MOBILE_APP_BUNDLE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'DOMAIN', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'OAUTH2_CONFIGURATION_TEMPLATE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'TENANT_PROFILE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'TB_RESOURCE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'QUEUE', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'NOTIFICATION', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'MOBILE_APP_SETTINGS', 'ALL'),
        ('10000000-0000-0000-0000-000000000001', 'ANDROID_APP', 'ALL')
    ON CONFLICT (role_id, resource, operation) DO NOTHING;

    -- 租户管理员（TenantAdminPermissions）
    INSERT INTO tb_role_permission (role_id, resource, operation) VALUES
        ('10000000-0000-0000-0000-000000000002', 'ADMIN_SETTINGS', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'ALARM', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'ASSET', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'DEVICE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'CUSTOMER', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'DASHBOARD', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'ENTITY_VIEW', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'TENANT', 'READ'),
        ('10000000-0000-0000-0000-000000000002', 'TENANT', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000002', 'TENANT', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000002', 'RULE_CHAIN', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'USER', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'WIDGETS_BUNDLE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'WIDGET_TYPE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'DEVICE_PROFILE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'ASSET_PROFILE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'API_USAGE_STATE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'TB_RESOURCE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'OTA_PACKAGE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'EDGE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'RPC', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'QUEUE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'VERSION_CONTROL', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'NOTIFICATION', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'MOBILE_APP_SETTINGS', 'READ'),
        ('10000000-0000-0000-0000-000000000002', 'OAUTH2_CLIENT', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'OAUTH2_CONFIGURATION_TEMPLATE', 'READ'),
        ('10000000-0000-0000-0000-000000000002', 'MOBILE_APP', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'MOBILE_APP_BUNDLE', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'JOB', 'ALL'),
        ('10000000-0000-0000-0000-000000000002', 'AI_MODEL', 'ALL')
    ON CONFLICT (role_id, resource, operation) DO NOTHING;

    -- 租户只读用户（TenantViewerPermissions）
    INSERT INTO tb_role_permission (role_id, resource, operation) VALUES
        ('10000000-0000-0000-0000-000000000003', 'DEVICE', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'DEVICE', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000003', 'DEVICE', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000003', 'ASSET', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'ASSET', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000003', 'ASSET', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000003', 'ENTITY_VIEW', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'ENTITY_VIEW', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000003', 'ENTITY_VIEW', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000003', 'DASHBOARD', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'DASHBOARD', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000003', 'DASHBOARD', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000003', 'ALARM', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'ALARM', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000003', 'ALARM', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000003', 'CUSTOMER', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'CUSTOMER', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000003', 'CUSTOMER', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000003', 'DEVICE_PROFILE', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'ASSET_PROFILE', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'TB_RESOURCE', 'READ'),
        ('10000000-0000-0000-0000-000000000003', 'USER', 'READ')
    ON CONFLICT (role_id, resource, operation) DO NOTHING;

    -- 客户用户（CustomerUserPermissions）
    INSERT INTO tb_role_permission (role_id, resource, operation) VALUES
        ('10000000-0000-0000-0000-000000000004', 'ALARM', 'ALL'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'READ_CREDENTIALS'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'RPC_CALL'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'CLAIM_DEVICES'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'WRITE'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'WRITE_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET', 'WRITE_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'READ_CREDENTIALS'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'RPC_CALL'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'CLAIM_DEVICES'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'WRITE'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'WRITE_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE', 'WRITE_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'CUSTOMER', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'CUSTOMER', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'CUSTOMER', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'DASHBOARD', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'DASHBOARD', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'DASHBOARD', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'READ_CREDENTIALS'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'RPC_CALL'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'CLAIM_DEVICES'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'WRITE'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'WRITE_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'ENTITY_VIEW', 'WRITE_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'USER', 'ALL'),
        ('10000000-0000-0000-0000-000000000004', 'WIDGETS_BUNDLE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'WIDGET_TYPE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'READ_CREDENTIALS'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'READ_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'READ_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'RPC_CALL'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'CLAIM_DEVICES'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'WRITE'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'WRITE_ATTRIBUTES'),
        ('10000000-0000-0000-0000-000000000004', 'EDGE', 'WRITE_TELEMETRY'),
        ('10000000-0000-0000-0000-000000000004', 'RPC', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'DEVICE_PROFILE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'ASSET_PROFILE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'TB_RESOURCE', 'READ'),
        ('10000000-0000-0000-0000-000000000004', 'MOBILE_APP_SETTINGS', 'READ')
    ON CONFLICT (role_id, resource, operation) DO NOTHING;

    RAISE NOTICE '角色-权限矩阵种子数据写入完成（已存在记录自动跳过）';
END $$;

-- ============ 统一 tab 式菜单为侧栏目录（幂等，v2） ============
-- 通知中心/移动中心/设置 原为页面内 tab 展示，统一为左侧目录 + 子菜单结构
UPDATE tb_menu SET menu_type = 1
WHERE menu_id IN ('notifications_center', 'mobile_center', 'settings') AND menu_type = 2;

-- 目录授权自动补挂其下启用子页面（幂等：授权目录即授权其下全部启用页面）
INSERT INTO tb_role_menu (role_id, menu_id)
SELECT rm.role_id, m.id
FROM tb_role_menu rm
JOIN tb_menu parent ON parent.id = rm.menu_id AND parent.menu_type = 1
JOIN tb_menu m ON m.parent_id = parent.id AND m.status = 1
ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ============ 区域大菜单（幂等，v3） ============
-- 「区域配置」(tenant_profiles) 与「区域」(tenants) 收进「区域」目录下
DO $$
DECLARE
    regions_id uuid := '20000000-0000-0000-0000-000000000068';
BEGIN
    INSERT INTO tb_menu (id, created_time, menu_id, parent_id, name, path, icon, menu_type, sort_order, status) VALUES
        (regions_id, (extract(epoch from now()) * 1000)::bigint, 'regions', NULL, 'platform.regions', '/regions', 'map', 1, 3, 1)
    ON CONFLICT (menu_id) DO NOTHING;

    UPDATE tb_menu SET parent_id = regions_id
    WHERE menu_id IN ('tenant_profiles', 'tenants');

    -- 已拥有子菜单的角色自动获得目录授权（前端按目录 sortOrder 排序，缺授权会排到最后）
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT DISTINCT rm.role_id, regions_id
    FROM tb_role_menu rm
    JOIN tb_menu m ON m.id = rm.menu_id AND m.menu_id IN ('tenant_profiles', 'tenants')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    RAISE NOTICE '区域大菜单迁移完成';
END $$;

-- ============ 菜单可见性调整（幂等，v4） ============
-- 区域业务未使用「客户」概念，全局隐藏；同时启用自研「安卓应用」菜单
DO $$
BEGIN
    UPDATE tb_menu SET status = 0 WHERE menu_id = 'customers';
    UPDATE tb_menu SET status = 1 WHERE menu_id = 'android_apps';
    RAISE NOTICE '菜单可见性调整完成';
END $$;

-- ============ 前端菜单分组与角色范围（幂等，v5） ============
-- 平台管理目录仅系统管理员使用；区域人员目录仅区域管理员（TENANT_ADMIN）使用
DO $$
DECLARE
    platform_id   uuid := '20000000-0000-0000-0000-0000000000a1';
    personnel_id  uuid := '20000000-0000-0000-0000-0000000000a2';
    sys_role_id   uuid := '10000000-0000-0000-0000-000000000001';
    tenant_role_id uuid := '10000000-0000-0000-0000-000000000002';
BEGIN
    INSERT INTO tb_menu (id, created_time, menu_id, parent_id, name, path, icon, menu_type, sort_order, status) VALUES
        (platform_id, (extract(epoch from now()) * 1000)::bigint, 'platform_management', NULL, '平台管理', '/platform-management', 'monitor-cog', 1, 1, 1),
        (personnel_id, (extract(epoch from now()) * 1000)::bigint, 'region_personnel', NULL, '区域人员', '/region-personnel', 'user-cog', 1, 5, 1)
    ON CONFLICT (menu_id) DO NOTHING;

    -- 区域管理员不再拥有移动中心与角色管理
    DELETE FROM tb_role_menu rm
    USING tb_menu m
    WHERE rm.menu_id = m.id
      AND rm.role_id = tenant_role_id
      AND m.menu_id IN ('mobile_center', 'mobile_bundles', 'mobile_apps', 'mobile_qr_code_widget',
                        'android_apps', 'android_app_displays', 'role_management');

    -- 区域管理员获得区域人员目录及子菜单
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT tenant_role_id, id FROM tb_menu
    WHERE menu_id IN ('region_personnel', 'region_admins', 'region_viewers')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 系统管理员获得平台管理目录
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT sys_role_id, platform_id
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    RAISE NOTICE '菜单分组与角色范围调整完成';
END $$;

-- ============ 菜单分组与新版 Vue3 对齐（幂等，v6） ============
-- 老版 Angular 与新版 Vue3 使用同一套目录：监控中心/资产中心/规则引擎/区域管理，
-- 平台管理下挂区域运营/权限配置/移动应用；同时恢复区域管理员的设置、通知中心、移动中心入口。
DO $$
DECLARE
    monitor_id       uuid := '20000000-0000-0000-0000-0000000000b1';
    asset_id         uuid := '20000000-0000-0000-0000-0000000000b2';
    rule_id          uuid := '20000000-0000-0000-0000-0000000000b3';
    region_mgmt_id   uuid := '20000000-0000-0000-0000-0000000000b4';
    alarms_center_id uuid := '20000000-0000-0000-0000-0000000000b5';
    calc_fields_id   uuid := '20000000-0000-0000-0000-0000000000b6';
    rule_chain_ledger_id uuid := '20000000-0000-0000-0000-0000000000b7';
    calc_field_ledger_id uuid := '20000000-0000-0000-0000-0000000000b8';
    sl651_station_id uuid := '20000000-0000-0000-0000-0000000000b9';
    platform_id      uuid;
    regions_id       uuid;
    mobile_id        uuid;
    sys_role_id      uuid := '10000000-0000-0000-0000-000000000001';
    tenant_role_id   uuid := '10000000-0000-0000-0000-000000000002';
    viewer_role_id   uuid := '10000000-0000-0000-0000-000000000003';
    customer_role_id uuid := '10000000-0000-0000-0000-000000000004';
BEGIN
    SELECT id INTO platform_id FROM tb_menu WHERE menu_id = 'platform_management';
    SELECT id INTO regions_id FROM tb_menu WHERE menu_id = 'regions';
    SELECT id INTO mobile_id FROM tb_menu WHERE menu_id = 'mobile_center';

    INSERT INTO tb_menu (id, created_time, menu_id, parent_id, name, path, icon, menu_type, sort_order, status) VALUES
        (monitor_id, (extract(epoch from now()) * 1000)::bigint, 'monitor_center', NULL, '监控中心', '/monitor-center', 'dashboard', 1, 3, 1),
        (asset_id, (extract(epoch from now()) * 1000)::bigint, 'asset_center', NULL, '资产中心', '/asset-center', 'category', 1, 4, 1),
        (rule_id, (extract(epoch from now()) * 1000)::bigint, 'rule_engine', NULL, '规则引擎', '/rule-engine', 'account_tree', 1, 5, 1),
        (region_mgmt_id, (extract(epoch from now()) * 1000)::bigint, 'region_management', NULL, '区域管理', '/region-management', 'map', 1, 6, 1),
        (alarms_center_id, (extract(epoch from now()) * 1000)::bigint, 'alarms_center', monitor_id, '报警中心', '/alarms', 'mdi:alert-outline', 1, 2, 1),
        (calc_fields_id, (extract(epoch from now()) * 1000)::bigint, 'calculated_fields', rule_id, '计算字段', '/calculatedFields', 'functions', 2, 58, 1),
        (rule_chain_ledger_id, (extract(epoch from now()) * 1000)::bigint, 'rule_chain_ledger', rule_id, '规则链台账', '/ruleChainsLedger', 'account_tree', 2, 59, 1),
        (calc_field_ledger_id, (extract(epoch from now()) * 1000)::bigint, 'calculated_field_ledger', rule_id, '计算字段台账', '/calculatedFieldsLedger', 'functions', 2, 60, 1),
        (sl651_station_id, (extract(epoch from now()) * 1000)::bigint, 'sl651_stations', rule_id, '站码管理', '/sl651Stations', 'radio-tower', 2, 61, 1)
    ON CONFLICT (menu_id) DO NOTHING;

    -- 目录归属
    UPDATE tb_menu SET parent_id = monitor_id WHERE menu_id IN ('dashboards', 'alarms_center');
    UPDATE tb_menu SET parent_id = asset_id WHERE menu_id IN ('entities', 'profiles', 'features');
    UPDATE tb_menu SET parent_id = rule_id WHERE menu_id IN ('rule_chains', 'calculated_fields');
    UPDATE tb_menu SET parent_id = region_mgmt_id WHERE menu_id IN ('region_users');
    UPDATE tb_menu SET parent_id = platform_id WHERE menu_id IN ('regions', 'security_settings', 'mobile_center');
    UPDATE tb_menu SET parent_id = mobile_id WHERE menu_id IN ('android_apps', 'android_app_displays');

    -- 排序：与前端分组顺序保持一致
    UPDATE tb_menu SET sort_order = 1 WHERE menu_id = 'home';
    UPDATE tb_menu SET sort_order = 2 WHERE menu_id = 'platform_management';
    UPDATE tb_menu SET sort_order = 7 WHERE menu_id = 'notifications_center';
    UPDATE tb_menu SET sort_order = 8 WHERE menu_id = 'resources';
    UPDATE tb_menu SET sort_order = 9 WHERE menu_id = 'security_settings';
    UPDATE tb_menu SET sort_order = 10 WHERE menu_id = 'edge_management';
    UPDATE tb_menu SET sort_order = 11 WHERE menu_id = 'settings';
    UPDATE tb_menu SET sort_order = 12 WHERE menu_id = 'api_usage';
    UPDATE tb_menu SET sort_order = 3 WHERE menu_id = 'regions';
    UPDATE tb_menu SET sort_order = 1 WHERE menu_id IN ('dashboards', 'platform_devices');
    UPDATE tb_menu SET sort_order = 2 WHERE menu_id IN ('alarms_center', 'tenants');
    UPDATE tb_menu SET sort_order = 3 WHERE menu_id = 'tenant_profiles';
    UPDATE tb_menu SET sort_order = 47 WHERE menu_id = 'rule_chain_sync';
    UPDATE tb_menu SET sort_order = 38 WHERE menu_id = 'ai_models';

    -- 区域管理员：恢复通知中心/设置/移动中心入口，并授权新目录与计算字段
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT tenant_role_id, id FROM tb_menu
    WHERE menu_id IN ('monitor_center', 'asset_center', 'rule_engine', 'region_management',
                      'alarms_center', 'calculated_fields',
                      'notifications_center', 'notification_inbox', 'notification_sent',
                      'notification_recipients', 'notification_templates', 'notification_rules',
                      'settings', 'home_settings', 'notification_settings', 'repository_settings',
                      'auto_commit_settings', 'trendz_settings', 'ai_models',
                      'mobile_center', 'mobile_bundles', 'mobile_apps')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 只读用户 / 客户用户：新目录授权
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT viewer_role_id, id FROM tb_menu
    WHERE menu_id IN ('monitor_center', 'asset_center', 'alarms_center')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT customer_role_id, id FROM tb_menu
    WHERE menu_id IN ('monitor_center', 'asset_center', 'alarms_center')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 系统管理员：平台管理目录下的新分组授权（移动应用/区域运营/权限配置）
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT sys_role_id, id FROM tb_menu
    WHERE menu_id IN ('platform_management', 'regions', 'security_settings', 'mobile_center',
                      'rule_engine', 'rule_chain_ledger', 'calculated_field_ledger', 'sl651_stations')
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    -- 边缘管理是租户级能力，平台管理员无租户上下文，回收其授权
    DELETE FROM tb_role_menu
    WHERE role_id = sys_role_id
      AND menu_id IN (SELECT id FROM tb_menu WHERE menu_id IN ('edge_management', 'edges', 'rulechain_templates'));

    RAISE NOTICE '菜单分组与新版 Vue3 对齐完成（v6）';
END $$;

-- ============ 属性下发（设备配置下发）菜单（幂等，v7） ============
-- 入口：资产中心 → 实体 → 设备配置下发，路径 /entities/device-config-push，仅租户管理员可见（写操作功能）。
DO $$
DECLARE
    device_config_push_id uuid := '20000000-0000-0000-0000-0000000000c1';
    tenant_role_id        uuid := '10000000-0000-0000-0000-000000000002';
BEGIN
    INSERT INTO tb_menu (id, created_time, menu_id, parent_id, name, path, icon, menu_type, sort_order, status)
    VALUES (device_config_push_id, (extract(epoch from now()) * 1000)::bigint,
            'device_config_push',
            (SELECT id FROM tb_menu WHERE menu_id = 'entities'),
            '设备配置下发', '/entities/device-config-push', 'system_update', 2, 50, 1)
    ON CONFLICT (menu_id) DO NOTHING;

    -- 租户管理员授权（父级目录 entities/asset_center 已有授权）
    INSERT INTO tb_role_menu (role_id, menu_id)
    SELECT tenant_role_id, id FROM tb_menu WHERE menu_id = 'device_config_push'
    ON CONFLICT (role_id, menu_id) DO NOTHING;

    RAISE NOTICE '属性下发菜单种子完成（v7）';
END $$;
