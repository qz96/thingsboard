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
package org.thingsboard.server.service.install;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.FileCopyUtils;

import java.nio.charset.StandardCharsets;

/**
 * RBAC 菜单与角色配置化：数据库迁移与种子数据初始化器。
 * <p>
 * 每次应用启动时执行（幂等）：
 * <ol>
 *     <li>创建 RBAC 5 张表（tb_menu/tb_role/tb_role_menu/tb_role_permission/tb_user_role，已存在则跳过）</li>
 *     <li>写入种子数据：菜单目录 + 4 个系统预置角色（权限矩阵从 4 个 PermissionChecker 搬迁，已存在则跳过）</li>
 * </ol>
 * SQL 脚本位于 dao 模块 resources：sql/rbac/rbac-schema.sql 与 sql/rbac/rbac-seed.sql，
 * 也可在存量库上手工执行：psql -U postgres -d thingsboard -f rbac-schema.sql / rbac-seed.sql
 */
@Component
@Slf4j
public class RbacDatabaseMigrator implements ApplicationRunner {

    private static final String RBAC_SCHEMA_SQL = "sql/rbac/rbac-schema.sql";
    private static final String RBAC_SEED_SQL = "sql/rbac/rbac-seed.sql";

    private final JdbcTemplate jdbcTemplate;
    private final ResourceLoader resourceLoader;
    private final Environment environment;

    @Autowired
    public RbacDatabaseMigrator(JdbcTemplate jdbcTemplate, ResourceLoader resourceLoader, Environment environment) {
        this.jdbcTemplate = jdbcTemplate;
        this.resourceLoader = resourceLoader;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (environment.acceptsProfiles(Profiles.of("install"))) {
            log.info("Install profile detected: RBAC migration will be executed at the end of the installation");
            return;
        }
        migrate();
    }

    /**
     * 执行 RBAC 建表与种子数据迁移（幂等）。安装流程在核心建表完成后显式调用，
     * 避免 ApplicationRunner 先于安装逻辑执行导致空库上 tenant 表不存在而中断安装。
     */
    public void migrate() throws Exception {
        long startTs = System.currentTimeMillis();
        log.info("Starting RBAC database migration (schema + seed data, idempotent)");
        executeSqlScript(RBAC_SCHEMA_SQL);
        executeSqlScript(RBAC_SEED_SQL);
        log.info("RBAC database migration finished in {} ms", System.currentTimeMillis() - startTs);
    }

    private void executeSqlScript(String location) throws Exception {
        Resource resource = resourceLoader.getResource(ResourceLoader.CLASSPATH_URL_PREFIX + location);
        if (!resource.exists()) {
            resource = new ClassPathResource(location);
        }
        String sql = FileCopyUtils.copyToString(
                new java.io.InputStreamReader(resource.getInputStream(), StandardCharsets.UTF_8));
        try {
            jdbcTemplate.execute(sql);
            log.info("Successfully executed RBAC migration script: {}", location);
        } catch (Exception e) {
            log.error("Failed to execute RBAC migration script: {}", location, e);
            throw e;
        }
    }

}
