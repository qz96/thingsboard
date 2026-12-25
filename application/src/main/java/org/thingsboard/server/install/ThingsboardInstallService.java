// SPDX-FileCopyrightText: Copyright The Thingsboard Authors
// SPDX-License-Identifier: Apache-2.0
package org.thingsboard.server.install;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.util.FileCopyUtils;
import org.thingsboard.server.service.component.ComponentDiscoveryService;
import org.thingsboard.server.service.install.DatabaseEntitiesUpgradeService;
import org.thingsboard.server.service.install.DatabaseSchemaSettingsService;
import org.thingsboard.server.service.install.EntityDatabaseSchemaService;
import org.thingsboard.server.service.install.InstallScripts;
import org.thingsboard.server.service.install.NoSqlKeyspaceService;
import org.thingsboard.server.service.install.RbacDatabaseMigrator;
import org.thingsboard.server.service.install.SystemDataLoaderService;
import org.thingsboard.server.service.install.TsDatabaseSchemaService;
import org.thingsboard.server.service.install.TsLatestDatabaseSchemaService;
import org.thingsboard.server.service.install.migrate.TsLatestMigrateService;
import org.thingsboard.server.service.install.update.CacheCleanupService;
import org.thingsboard.server.service.install.update.DataUpdateService;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
@Profile("install")
@Slf4j
public class ThingsboardInstallService {

    @Value("${install.upgrade:false}")
    private Boolean isUpgrade;

    @Value("${install.upgrade.from_version:}")
    private String upgradeFromVersion;

    @Value("${install.load_demo:false}")
    private Boolean loadDemo;

    @Value("${state.persistToTelemetry:false}")
    private boolean persistToTelemetry;

    @Autowired
    private EntityDatabaseSchemaService entityDatabaseSchemaService;

    @Autowired(required = false)
    private NoSqlKeyspaceService noSqlKeyspaceService;

    @Autowired
    private TsDatabaseSchemaService tsDatabaseSchemaService;

    @Autowired(required = false)
    private TsLatestDatabaseSchemaService tsLatestDatabaseSchemaService;

    @Autowired
    private DatabaseEntitiesUpgradeService databaseEntitiesUpgradeService;

    @Autowired
    private ComponentDiscoveryService componentDiscoveryService;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private SystemDataLoaderService systemDataLoaderService;

    @Autowired
    private DataUpdateService dataUpdateService;

    @Autowired
    private CacheCleanupService cacheCleanupService;

    @Autowired(required = false)
    private TsLatestMigrateService latestMigrateService;

    @Autowired
    private InstallScripts installScripts;

    @Autowired
    private RbacDatabaseMigrator rbacDatabaseMigrator;

    @Autowired
    private org.thingsboard.server.service.install.AttributePushDatabaseMigrator attributePushDatabaseMigrator;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;


    @Autowired
    private DatabaseSchemaSettingsService databaseSchemaVersionService;

    public void performInstall() {
        try {
            if (isUpgrade) {
                if ("cassandra-latest-to-postgres".equals(upgradeFromVersion)) {
                    log.info("Migrating ThingsBoard latest timeseries data from cassandra to SQL database ...");
                    latestMigrateService.migrate();
                } else {
                    // TODO DON'T FORGET to update SUPPORTED_VERSIONS_FROM in DefaultDatabaseSchemaSettingsService
                    databaseSchemaVersionService.validateSchemaSettings();
                    String fromVersion = databaseSchemaVersionService.getDbSchemaVersion();
                    String toVersion = databaseSchemaVersionService.getPackageSchemaVersion();
                    log.info("Upgrading ThingsBoard from version {} to {} ...", fromVersion, toVersion);
                    cacheCleanupService.clearCache();
                    // Apply the schema_update.sql script. The script may include DDL statements to change structure
                    // of *existing* tables and DML statements to manipulate the DB records.
                    databaseEntitiesUpgradeService.upgradeDatabase();
                    // All new tables that do not have any data will be automatically created here.
                    entityDatabaseSchemaService.createDatabaseSchema(false);
                    // Re-create all views, functions.
                    entityDatabaseSchemaService.createOrUpdateViewsAndFunctions();
                    entityDatabaseSchemaService.createOrUpdateDeviceInfoView(persistToTelemetry);
                    // Creates missing indexes.
                    entityDatabaseSchemaService.createDatabaseIndexes();

                    // TODO: cleanup update code after each release
                    systemDataLoaderService.updateDefaultNotificationConfigs(false);

                    // Runs upgrade scripts that are not possible in plain SQL.
                    dataUpdateService.updateData();
                    log.info("Updating system data...");
                    dataUpdateService.upgradeRuleNodes();
                    systemDataLoaderService.loadSystemWidgets();
                    installScripts.loadSystemLwm2mResources();
                    installScripts.loadSystemImagesAndResources();
                    entityDatabaseSchemaService.generateClusterIdIfNotExist();
                    databaseSchemaVersionService.updateSchemaVersion();
                }
                log.info("Migrating RBAC database schema and seed data...");
                rbacDatabaseMigrator.migrate();
                installForkExtraSchemas();
                log.info("Upgrade finished successfully!");

            } else {

                log.info("Starting ThingsBoard Installation...");

                log.info("Installing DataBase schema for entities...");

                entityDatabaseSchemaService.createDatabaseSchema();
                databaseSchemaVersionService.createSchemaSettings();

                entityDatabaseSchemaService.createOrUpdateViewsAndFunctions();
                entityDatabaseSchemaService.createOrUpdateDeviceInfoView(persistToTelemetry);

                log.info("Installing DataBase schema for timeseries...");

                if (noSqlKeyspaceService != null) {
                    noSqlKeyspaceService.createDatabaseSchema();
                }

                tsDatabaseSchemaService.createDatabaseSchema();

                if (tsLatestDatabaseSchemaService != null) {
                    tsLatestDatabaseSchemaService.createDatabaseSchema();
                }

                log.info("Loading system data...");

                componentDiscoveryService.discoverComponents();

                systemDataLoaderService.createSysAdmin();
                systemDataLoaderService.createDefaultTenantProfiles();
                systemDataLoaderService.createAdminSettings();
                systemDataLoaderService.createRandomJwtSettings();
                systemDataLoaderService.loadSystemWidgets();
                systemDataLoaderService.createOAuth2Templates();
                systemDataLoaderService.createQueues();
                systemDataLoaderService.createDefaultNotificationConfigs();

//                systemDataLoaderService.loadSystemPlugins();
//                systemDataLoaderService.loadSystemRules();
                installScripts.loadSystemLwm2mResources();
                installScripts.loadSystemImagesAndResources();

                entityDatabaseSchemaService.generateClusterIdIfNotExist();

                if (loadDemo) {
                    log.info("Loading demo data...");
                    systemDataLoaderService.loadDemoData();
                }
                log.info("Migrating RBAC database schema and seed data...");
                rbacDatabaseMigrator.migrate();
                log.info("Migrating attribute push database schema...");
                attributePushDatabaseMigrator.migrate();
                installForkExtraSchemas();
                log.info("Installation finished successfully!");
            }
        } catch (Exception e) {
            log.error("Unexpected error during ThingsBoard installation!", e);
            throw new ThingsboardInstallException("Unexpected error during ThingsBoard installation!", e);
        } finally {
            SpringApplication.exit(context);
        }
    }

    /**
     * fork 自带的补充 schema（此前仅存在于升级脚本或从未执行，全新库缺表导致前端报 Database error）。
     * 脚本均幂等（CREATE TABLE IF NOT EXISTS），安装与升级分支均执行：
     * <ul>
     *     <li>sql/schema-android-app.sql：移动中心 → 下载二维码配置（tb_android_app_display）。</li>
     * </ul>
     */
    private void installForkExtraSchemas() {
        List<String> scripts = List.of(
                "sql/schema-android-app.sql");
        for (String location : scripts) {
            try {
                String sql = FileCopyUtils.copyToString(new InputStreamReader(
                        context.getResource("classpath:" + location).getInputStream(),
                        StandardCharsets.UTF_8));
                jdbcTemplate.execute(sql);
                log.info("Fork extra schema installed (idempotent): {}", location);
            } catch (Exception e) {
                log.warn("Failed to install fork extra schema: {}", location, e);
            }
        }
    }

}
