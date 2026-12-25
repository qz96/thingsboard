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

import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.service.attributepush.model.AttributePushTask;
import org.thingsboard.server.service.attributepush.model.AttributePushTaskItem;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 属性下发任务持久层（JdbcTemplate 直连，自定义表不走 TB JPA 实体体系）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class AttributePushDao {

    private static final RowMapper<AttributePushTask> TASK_MAPPER = AttributePushDao::mapTask;
    private static final RowMapper<AttributePushTaskItem> ITEM_MAPPER = AttributePushDao::mapItem;

    private final JdbcTemplate jdbcTemplate;

    // ==================== 任务 ====================

    public void insertTask(AttributePushTask task) {
        jdbcTemplate.update("""
                INSERT INTO attribute_push_task
                    (id, tenant_id, name, scope, attributes, device_filter, only_keys,
                     auto_inc_version, total_cnt, success_cnt, fail_cnt, status, creator, created_time, updated_time)
                VALUES (?, ?, ?, ?, ?::jsonb, ?::jsonb, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                task.getId(), task.getTenantId(), task.getName(), task.getScope(),
                toJson(task.getAttributes()), toJson(task.getDeviceFilter()), toJson(task.getOnlyKeys()),
                task.isAutoIncVersion(), task.getTotalCnt(), task.getSuccessCnt(), task.getFailCnt(),
                task.getStatus(), task.getCreator(), task.getCreatedTime(), task.getUpdatedTime());
    }

    public AttributePushTask getTask(TenantId tenantId, UUID taskId) {
        List<AttributePushTask> list = jdbcTemplate.query("""
                SELECT * FROM attribute_push_task WHERE tenant_id = ? AND id = ?
                """, TASK_MAPPER, tenantId.getId(), taskId);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 内部执行引擎使用：不带租户条件按 id 读取任务。
     */
    public AttributePushTask getTaskInternal(UUID taskId) {
        List<AttributePushTask> list = jdbcTemplate.query(
                "SELECT * FROM attribute_push_task WHERE id = ?", TASK_MAPPER, taskId);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * 应用重启恢复：查询执行中且仍有待执行/执行中明细的任务。
     */
    public List<UUID> listInterruptedTasks() {
        return jdbcTemplate.query("""
                SELECT DISTINCT t.id FROM attribute_push_task t
                WHERE t.status = 1
                  AND EXISTS (SELECT 1 FROM attribute_push_task_item i WHERE i.task_id = t.id AND i.status IN (0, 1))
                """, (rs, rowNum) -> rs.getObject("id", UUID.class));
    }

    public PageData<AttributePushTask> listTasks(TenantId tenantId, Pageable pageable, String textSearch) {
        String where = " tenant_id = ? " + (textSearch != null && !textSearch.isBlank() ? " AND name ILIKE ? " : "");
        Object[] params = textSearch != null && !textSearch.isBlank()
                ? new Object[]{tenantId.getId(), "%" + textSearch + "%"}
                : new Object[]{tenantId.getId()};
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM attribute_push_task WHERE " + where, Long.class, params);
        String sql = "SELECT * FROM attribute_push_task WHERE " + where +
                " ORDER BY created_time DESC LIMIT ? OFFSET ?";
        List<AttributePushTask> tasks = jdbcTemplate.query(sql, TASK_MAPPER,
                appendParams(params, pageable.getPageSize(), (long) pageable.getOffset()));
        int totalInt = total == null ? 0 : total.intValue();
        boolean hasNext = (long) pageable.getOffset() + tasks.size() < totalInt;
        return new PageData<>(tasks, (int) Math.ceil((double) totalInt / pageable.getPageSize()), totalInt, hasNext);
    }

    public void updateTaskCounts(UUID taskId, long ts) {
        jdbcTemplate.update("""
                UPDATE attribute_push_task t
                SET success_cnt = COALESCE(s.sc, 0),
                    fail_cnt    = COALESCE(s.fc, 0),
                    updated_time = ?
                FROM (
                    SELECT COUNT(*) FILTER (WHERE status = 2) AS sc,
                           COUNT(*) FILTER (WHERE status = 3) AS fc
                    FROM attribute_push_task_item WHERE task_id = ?
                ) s
                WHERE t.id = ?
                """, ts, taskId, taskId);
    }

    public void updateTaskStatus(UUID taskId, int status, long ts) {
        jdbcTemplate.update(
                "UPDATE attribute_push_task SET status = ?, updated_time = ? WHERE id = ?", status, ts, taskId);
    }

    public void deleteTask(TenantId tenantId, UUID taskId) {
        jdbcTemplate.update(
                "DELETE FROM attribute_push_task_item WHERE tenant_id = ? AND task_id = ?", tenantId.getId(), taskId);
        jdbcTemplate.update(
                "DELETE FROM attribute_push_task WHERE tenant_id = ? AND id = ?", tenantId.getId(), taskId);
    }

    // ==================== 明细 ====================

    public void insertItems(List<AttributePushTaskItem> items) {
        jdbcTemplate.batchUpdate("""
                INSERT INTO attribute_push_task_item
                    (id, task_id, tenant_id, device_id, device_name, status, error_msg, attempts, created_time, last_time)
                VALUES (?, ?, ?, ?, ?, ?, NULL, 0, ?, NULL)
                """, items, items.size(), (ps, item) -> {
            ps.setObject(1, item.getId());
            ps.setObject(2, item.getTaskId());
            ps.setObject(3, item.getTenantId());
            ps.setObject(4, item.getDeviceId());
            ps.setString(5, item.getDeviceName());
            ps.setInt(6, item.getStatus());
            ps.setLong(7, item.getCreatedTime());
        });
    }

    public List<AttributePushTaskItem> getPendingItems(UUID taskId, int limit) {
        return jdbcTemplate.query("""
                SELECT * FROM attribute_push_task_item
                WHERE task_id = ? AND status = 0
                ORDER BY created_time, id
                LIMIT ?
                """, ITEM_MAPPER, taskId, limit);
    }

    public int countPendingItems(UUID taskId) {
        Long c = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM attribute_push_task_item WHERE task_id = ? AND status IN (0, 1)", Long.class, taskId);
        return c == null ? 0 : c.intValue();
    }

    public PageData<AttributePushTaskItem> listItems(TenantId tenantId, UUID taskId, Integer status, Pageable pageable) {
        String where = " tenant_id = ? AND task_id = ? " +
                (status != null ? " AND status = ? " : "");
        List<Object> params = new ArrayList<>(List.of(tenantId.getId(), taskId));
        if (status != null) {
            params.add(status);
        }
        Long total = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM attribute_push_task_item WHERE " + where, Long.class, params.toArray());
        String sql = "SELECT * FROM attribute_push_task_item WHERE " + where +
                " ORDER BY status DESC, device_name LIMIT ? OFFSET ?";
        List<AttributePushTaskItem> items = jdbcTemplate.query(sql, ITEM_MAPPER,
                appendParams(params.toArray(), pageable.getPageSize(), (long) pageable.getOffset()));
        int totalInt = total == null ? 0 : total.intValue();
        boolean hasNext = (long) pageable.getOffset() + items.size() < totalInt;
        return new PageData<>(items, (int) Math.ceil((double) totalInt / pageable.getPageSize()), totalInt, hasNext);
    }

    public void setItemStatus(UUID itemId, UUID taskId, int status, String errorMsg, long ts) {
        jdbcTemplate.update("""
                UPDATE attribute_push_task_item
                SET status = ?, error_msg = ?, attempts = attempts + 1, last_time = ?
                WHERE id = ? AND task_id = ?
                """, status, errorMsg, ts, itemId, taskId);
    }

    public void resetFailedItems(UUID taskId, List<UUID> itemIds, long ts) {
        if (itemIds == null || itemIds.isEmpty()) {
            jdbcTemplate.update("""
                    UPDATE attribute_push_task_item
                    SET status = 0, error_msg = NULL, last_time = ?
                    WHERE task_id = ? AND status = 3
                    """, ts, taskId);
        } else {
            jdbcTemplate.update("""
                    UPDATE attribute_push_task_item
                    SET status = 0, error_msg = NULL, last_time = ?
                    WHERE task_id = ? AND status = 3 AND id = ANY(?)
                    """, ts, taskId, itemIds.toArray(UUID[]::new));
        }
    }

    // ==================== 清理 ====================

    public int deleteTasksOlderThan(long cutoffTs) {
        int items = jdbcTemplate.update("""
                DELETE FROM attribute_push_task_item
                WHERE task_id IN (SELECT id FROM attribute_push_task WHERE created_time < ?)
                """, cutoffTs);
        int tasks = jdbcTemplate.update("DELETE FROM attribute_push_task WHERE created_time < ?", cutoffTs);
        log.info("Attribute push cleanup: removed {} tasks and {} items older than {}", tasks, items, cutoffTs);
        return tasks;
    }

    // ==================== 工具 ====================

    private static AttributePushTask mapTask(ResultSet rs, int rowNum) throws SQLException {
        AttributePushTask task = new AttributePushTask();
        task.setId(rs.getObject("id", UUID.class));
        task.setTenantId(rs.getObject("tenant_id", UUID.class));
        task.setName(rs.getString("name"));
        task.setScope(rs.getString("scope"));
        task.setAttributes(parseJson(rs.getString("attributes")));
        task.setDeviceFilter(parseJson(rs.getString("device_filter")));
        task.setOnlyKeys(parseJson(rs.getString("only_keys")));
        task.setAutoIncVersion(rs.getBoolean("auto_inc_version"));
        task.setTotalCnt(rs.getInt("total_cnt"));
        task.setSuccessCnt(rs.getInt("success_cnt"));
        task.setFailCnt(rs.getInt("fail_cnt"));
        task.setStatus(rs.getInt("status"));
        task.setCreator(rs.getString("creator"));
        task.setCreatedTime(rs.getLong("created_time"));
        long updated = rs.getLong("updated_time");
        task.setUpdatedTime(rs.wasNull() ? null : updated);
        return task;
    }

    private static AttributePushTaskItem mapItem(ResultSet rs, int rowNum) throws SQLException {
        AttributePushTaskItem item = new AttributePushTaskItem();
        item.setId(rs.getObject("id", UUID.class));
        item.setTaskId(rs.getObject("task_id", UUID.class));
        item.setTenantId(rs.getObject("tenant_id", UUID.class));
        item.setDeviceId(rs.getObject("device_id", UUID.class));
        item.setDeviceName(rs.getString("device_name"));
        item.setStatus(rs.getInt("status"));
        item.setErrorMsg(rs.getString("error_msg"));
        item.setAttempts(rs.getInt("attempts"));
        item.setCreatedTime(rs.getLong("created_time"));
        long last = rs.getLong("last_time");
        item.setLastTime(rs.wasNull() ? null : last);
        return item;
    }

    private static JsonNode parseJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readTree(raw);
        } catch (Exception e) {
            return null;
        }
    }

    private static String toJson(JsonNode node) {
        return node == null ? null : node.toString();
    }

    private static Object[] appendParams(Object[] base, Object... extra) {
        Object[] result = new Object[base.length + extra.length];
        System.arraycopy(base, 0, result, 0, base.length);
        System.arraycopy(extra, 0, result, base.length, extra.length);
        return result;
    }

}
