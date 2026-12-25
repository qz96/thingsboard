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
package org.thingsboard.server.service.attributepush;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.thingsboard.server.queue.discovery.PartitionService;
import org.thingsboard.server.service.ttl.AbstractCleanUpService;

import java.util.concurrent.TimeUnit;

/**
 * 属性下发任务记录清理任务（过渡期普通 PG 环境兜底）。
 * <p>
 * TimescaleDB 环境下明细表由 retention policy 自动清理（见 AttributePushDatabaseMigrator），
 * 本任务删除任务元数据行及残留明细；未检测到扩展的环境则全量按保留期清理。
 * 首次调度时顺带执行一次被中断任务的恢复。
 */
@Service
@Slf4j
public class AttributePushCleanUpService extends AbstractCleanUpService {

    public static final String RANDOM_DELAY_INTERVAL_MS_EXPRESSION =
            "#{T(org.apache.commons.lang3.RandomUtils).nextLong(0, ${attributes.push.cleanup-interval-ms:86400000})}";

    @Value("${attributes.push.retention-days:180}")
    private int retentionDays;

    @Value("${attributes.push.cleanup-enabled:true}")
    private boolean cleanupEnabled;

    private final AttributePushDao dao;
    private final AttributePushService attributePushService;

    public AttributePushCleanUpService(PartitionService partitionService,
                                       AttributePushDao dao,
                                       AttributePushService attributePushService) {
        super(partitionService);
        this.dao = dao;
        this.attributePushService = attributePushService;
    }

    @Scheduled(initialDelayString = RANDOM_DELAY_INTERVAL_MS_EXPRESSION,
            fixedDelayString = "${attributes.push.cleanup-interval-ms:86400000}")
    public void cleanUp() {
        if (!cleanupEnabled || !isSystemTenantPartitionMine()) {
            return;
        }
        // 恢复被中断的任务（首次调度时执行）
        attributePushService.recoverInterruptedTasks();
        if (retentionDays <= 0) {
            return;
        }
        long cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays);
        try {
            dao.deleteTasksOlderThan(cutoff);
        } catch (Exception e) {
            log.warn("Failed to cleanup attribute push tasks older than {}", cutoff, e);
        }
    }

}
