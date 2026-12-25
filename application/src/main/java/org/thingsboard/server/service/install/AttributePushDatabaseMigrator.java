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
import org.springframework.beans.factory.annotation.Value;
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
 * 属性下发（设备配置下发）：数据库迁移器。
 * <p>
 * 每次应用启动时执行（幂等）：
 * <ol>
 *     <li>执行 sql/attributepush/attribute-push-schema.sql：创建 attribute_push_task / attribute_push_task_item 两张表（已存在则跳过），
 *         并在检测到 timescaledb 扩展时将明细表转换为 hypertable；</li>
 *     <li>检测到扩展时，按配置 attribute.push.retention-days（默认 180）写入数据保留策略（retention policy），
 *         已存在策略则先移除再按最新配置重建，保证配置变更可生效。</li>
 * </ol>
 * 未检测到扩展的环境（过渡期普通 PG）不做保留策略，清理由 AttributePushCleanupJob 兜底。
 * 也可手工执行：psql -U postgres -d thingsboard -f attribute-push-schema.sql
 */
@Component
@Slf4j
public class AttributePushDatabaseMigrator implements ApplicationRunner {

    private static final String SCHEMA_SQL = "sql/attributepush/attribute-push-schema.sql";
    private static final long DAY_MS = 86_400_000L;

    private final JdbcTemplate jdbcTemplate;
    private final ResourceLoader resourceLoader;
    private final Environment environment;

    @Value("${attributes.push.retention-days:180}")
    private int retentionDays;

    @Autowired
    public AttributePushDatabaseMigrator(JdbcTemplate jdbcTemplate,
                                         ResourceLoader resourceLoader,
                                         Environment environment) {
        this.jdbcTemplate = jdbcTemplate;
        this.resourceLoader = resourceLoader;
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (environment.acceptsProfiles(Profiles.of("install"))) {
            log.info("Install profile detected: attribute push migration will be executed at the end of the installation");
            return;
        }
        migrate();
    }

    public void migrate() throws Exception {
        long startTs = System.currentTimeMillis();
        log.info("Starting attribute push database migration (schema, idempotent)");
        executeSqlScript(SCHEMA_SQL);
        applyRetentionPolicyIfTimescale();
        log.info("Attribute push database migration finished in {} ms", System.currentTimeMillis() - startTs);
    }

    /**
     * TimescaleDB 环境下按配置维护明细表的数据保留策略（幂等，配置变更后重启即可生效）。
     */
    private void applyRetentionPolicyIfTimescale() {
        try {
            Boolean hasTsdb = jdbcTemplate.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM pg_extension WHERE extname = 'timescaledb')", Boolean.class);
            if (!Boolean.TRUE.equals(hasTsdb)) {
                log.info("TimescaleDB extension not detected, skip retention policy (cleanup job will handle retention)");
                return;
            }
            long retentionMs = retentionDays * DAY_MS;
            jdbcTemplate.execute("SELECT remove_retention_policy('attribute_push_task_item', if_exists => TRUE)");
            jdbcTemplate.execute("SELECT add_retention_policy('attribute_push_task_item', " + retentionMs + ")");
            log.info("TimescaleDB retention policy applied on attribute_push_task_item: {} days", retentionDays);
        } catch (Exception e) {
            // 保留策略失败不阻断启动：普通表环境/测试环境直接跳过
            log.warn("Failed to apply TimescaleDB retention policy on attribute_push_task_item, cleanup job will be used as fallback", e);
        }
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
            log.info("Successfully executed attribute push migration script: {}", location);
        } catch (Exception e) {
            log.error("Failed to execute attribute push migration script: {}", location, e);
            throw e;
        }
    }

}
