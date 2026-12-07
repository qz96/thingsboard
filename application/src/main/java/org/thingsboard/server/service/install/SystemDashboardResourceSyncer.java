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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.thingsboard.server.common.data.ResourceType;
import org.thingsboard.server.common.data.TbResourceInfo;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.dao.resource.ResourceService;
import org.thingsboard.server.queue.util.AfterStartUp;
import org.thingsboard.server.queue.util.TbCoreComponent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * 启动时将数据目录 resources/dashboards 下的系统仪表盘资源（i18n 占位符版）
 * 幂等同步到 tb_resource，替代官方 git 远程同步，避免本地汉化被上游英文版覆盖。
 */
@Service
@TbCoreComponent
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(value = "install.dashboard_resources.sync.enabled", havingValue = "true", matchIfMissing = true)
public class SystemDashboardResourceSyncer {

    private final InstallScripts installScripts;
    private final ResourceService resourceService;

    @AfterStartUp(order = AfterStartUp.REGULAR_SERVICE)
    public void sync() {
        Path dashboardsDir;
        try {
            // 数据目录未配置且自动探测失败时（如精简容器部署）跳过同步，不允许阻断应用启动
            dashboardsDir = Path.of(installScripts.getDataDir(), InstallScripts.RESOURCES_DIR, "dashboards");
        } catch (Exception e) {
            log.warn("System dashboard resources sync skipped: no valid data directory ({}), set install.data_dir to enable", e.getMessage());
            return;
        }
        if (!Files.isDirectory(dashboardsDir)) {
            log.info("System dashboard resources sync: no dashboards dir at {}, skipping", dashboardsDir);
            return;
        }
        try (Stream<Path> files = Files.list(dashboardsDir)) {
            files.filter(file -> file.getFileName().toString().endsWith(".json")).forEach(this::syncResource);
        } catch (Exception e) {
            log.error("Failed to sync system dashboard resources", e);
        }
    }

    private void syncResource(Path file) {
        String resourceKey = file.getFileName().toString();
        try {
            byte[] data = Files.readAllBytes(file);
            String etag = resourceService.calculateEtag(data);
            TbResourceInfo existing = resourceService.findSystemOrTenantResourceByEtag(TenantId.SYS_TENANT_ID, ResourceType.DASHBOARD, etag);
            if (existing != null && resourceKey.equals(existing.getResourceKey())) {
                log.debug("System dashboard resource {} is up-to-date, skipping", resourceKey);
                return;
            }
            resourceService.createOrUpdateSystemResource(ResourceType.DASHBOARD, null, resourceKey, data);
            log.info("System dashboard resource {} has been synced ({} bytes)", resourceKey, data.length);
        } catch (Exception e) {
            log.error("Failed to sync system dashboard resource {}", resourceKey, e);
        }
    }
}
