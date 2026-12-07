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
package org.thingsboard.server.service.platform;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thingsboard.common.util.JacksonUtil;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.RuleChainId;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.page.SortOrder;
import org.thingsboard.server.common.data.platform.ledger.CalculatedFieldLedgerInfo;
import org.thingsboard.server.common.data.platform.ledger.RuleChainCheckResult;
import org.thingsboard.server.common.data.platform.ledger.RuleChainLedgerInfo;
import org.thingsboard.server.common.data.rule.RuleChain;
import org.thingsboard.server.common.data.rule.RuleChainMetaData;
import org.thingsboard.server.common.data.rule.RuleNode;
import org.thingsboard.server.dao.cf.CalculatedFieldService;
import org.thingsboard.server.dao.rule.RuleChainService;
import org.thingsboard.server.service.rule.RuleChainSelfContainedChecker;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PlatformLedgerServiceImpl implements PlatformLedgerService {

    private static final Map<String, String> RULE_CHAIN_SORT_COLUMNS = new LinkedHashMap<>();
    private static final Map<String, String> CALCULATED_FIELD_SORT_COLUMNS = new LinkedHashMap<>();

    static {
        RULE_CHAIN_SORT_COLUMNS.put("name", "rc.name");
        RULE_CHAIN_SORT_COLUMNS.put("tenantTitle", "t.title");
        RULE_CHAIN_SORT_COLUMNS.put("type", "rc.type");
        RULE_CHAIN_SORT_COLUMNS.put("root", "rc.root");
        RULE_CHAIN_SORT_COLUMNS.put("nodeCount", "node_count");
        RULE_CHAIN_SORT_COLUMNS.put("createdTime", "rc.created_time");

        CALCULATED_FIELD_SORT_COLUMNS.put("name", "cf.name");
        CALCULATED_FIELD_SORT_COLUMNS.put("tenantTitle", "t.title");
        CALCULATED_FIELD_SORT_COLUMNS.put("type", "cf.type");
        CALCULATED_FIELD_SORT_COLUMNS.put("entityType", "cf.entity_type");
        CALCULATED_FIELD_SORT_COLUMNS.put("entityName", "entity_name");
        CALCULATED_FIELD_SORT_COLUMNS.put("createdTime", "cf.created_time");
    }

    private static final String RULE_CHAIN_SELECT = """
            SELECT rc.id, rc.tenant_id, t.title, t.additional_info,
                   rc.name, rc.type, rc.root, rc.debug_mode,
                   rc.additional_info, rc.created_time,
                   (SELECT count(*) FROM rule_node rn WHERE rn.rule_chain_id = rc.id) AS node_count
            FROM rule_chain rc
            JOIN tenant t ON t.id = rc.tenant_id
            """;

    private static final String CALCULATED_FIELD_SELECT = """
            SELECT cf.id, cf.tenant_id, t.title, t.additional_info,
                   cf.name, cf.type, cf.entity_type, cf.entity_id,
                   COALESCE(d.name, a.name, dp.name, ap.name, c.title) AS entity_name,
                   cf.configuration, cf.created_time
            FROM calculated_field cf
            JOIN tenant t ON t.id = cf.tenant_id
            LEFT JOIN device d          ON cf.entity_type = 'DEVICE'         AND d.id = cf.entity_id
            LEFT JOIN asset a           ON cf.entity_type = 'ASSET'          AND a.id = cf.entity_id
            LEFT JOIN device_profile dp ON cf.entity_type = 'DEVICE_PROFILE' AND dp.id = cf.entity_id
            LEFT JOIN asset_profile ap  ON cf.entity_type = 'ASSET_PROFILE'  AND ap.id = cf.entity_id
            LEFT JOIN customer c        ON cf.entity_type = 'CUSTOMER'       AND c.id = cf.entity_id
            """;

    @PersistenceContext
    private EntityManager em;

    private final RuleChainService ruleChainService;
    private final CalculatedFieldService calculatedFieldService;
    private final RuleChainSelfContainedChecker selfContainedChecker;

    @Override
    public PageData<RuleChainLedgerInfo> findRuleChains(String tenantId, String type, Boolean root,
                                                        PageLink pageLink) {
        List<Object> params = new ArrayList<>();
        String where = buildRuleChainWhere(tenantId, type, root, pageLink, params);

        Query countQuery = em.createNativeQuery("SELECT count(*) FROM rule_chain rc JOIN tenant t ON t.id = rc.tenant_id" + where);
        bind(countQuery, params);
        long total = toLong(countQuery.getSingleResult());

        Query dataQuery = em.createNativeQuery(RULE_CHAIN_SELECT + where
                + orderBy(pageLink, RULE_CHAIN_SORT_COLUMNS, "name", "rc.name"));
        bind(dataQuery, params);
        dataQuery.setFirstResult(pageLink.getPage() * pageLink.getPageSize());
        dataQuery.setMaxResults(pageLink.getPageSize());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = dataQuery.getResultList();
        List<RuleChainLedgerInfo> result = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            result.add(mapRuleChain(row));
        }
        return toPageData(result, total, pageLink);
    }

    @Override
    public RuleChainLedgerInfo findRuleChain(UUID tenantId, UUID ruleChainId) throws ThingsboardException {
        Query query = em.createNativeQuery(RULE_CHAIN_SELECT + " WHERE rc.tenant_id = ? AND rc.id = ?");
        query.setParameter(1, tenantId);
        query.setParameter(2, ruleChainId);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        if (rows.isEmpty()) {
            throw new ThingsboardException("规则链不存在", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        RuleChainLedgerInfo info = mapRuleChain(rows.get(0));

        RuleChainMetaData metaData = loadMetaData(tenantId, ruleChainId);
        List<RuleChainLedgerInfo.Node> nodes = new ArrayList<>();
        if (metaData != null && metaData.getNodes() != null) {
            for (RuleNode node : metaData.getNodes()) {
                nodes.add(new RuleChainLedgerInfo.Node(
                        node.getId() != null ? node.getId().getId() : null,
                        node.getName(), node.getType(), node.isDebugMode()));
            }
        }
        info.setNodes(nodes);
        info.setNodeCount(nodes.size());
        return info;
    }

    @Override
    public RuleChainCheckResult checkRuleChain(UUID tenantId, UUID ruleChainId) throws ThingsboardException {
        TenantId tid = TenantId.fromUUID(tenantId);
        RuleChain chain = ruleChainService.findRuleChainById(tid, new RuleChainId(ruleChainId));
        if (chain == null) {
            throw new ThingsboardException("规则链不存在", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        RuleChainMetaData metaData = loadMetaData(tenantId, ruleChainId);
        List<String> violations = metaData != null
                ? selfContainedChecker.check(chain, metaData)
                : List.of("无法加载规则链元数据");
        long nodeCount = metaData != null && metaData.getNodes() != null ? metaData.getNodes().size() : 0;
        return new RuleChainCheckResult(violations.isEmpty(), nodeCount, violations);
    }

    @Override
    public PageData<CalculatedFieldLedgerInfo> findCalculatedFields(String tenantId, String type, String entityType,
                                                                    PageLink pageLink) {
        List<Object> params = new ArrayList<>();
        String where = buildCalculatedFieldWhere(tenantId, type, entityType, pageLink, params);

        String countSql = """
                SELECT count(*)
                FROM calculated_field cf
                JOIN tenant t ON t.id = cf.tenant_id
                LEFT JOIN device d          ON cf.entity_type = 'DEVICE'         AND d.id = cf.entity_id
                LEFT JOIN asset a           ON cf.entity_type = 'ASSET'          AND a.id = cf.entity_id
                LEFT JOIN device_profile dp ON cf.entity_type = 'DEVICE_PROFILE' AND dp.id = cf.entity_id
                LEFT JOIN asset_profile ap  ON cf.entity_type = 'ASSET_PROFILE'  AND ap.id = cf.entity_id
                LEFT JOIN customer c        ON cf.entity_type = 'CUSTOMER'       AND c.id = cf.entity_id
                """ + where;
        Query countQuery = em.createNativeQuery(countSql);
        bind(countQuery, params);
        long total = toLong(countQuery.getSingleResult());

        Query dataQuery = em.createNativeQuery(CALCULATED_FIELD_SELECT + where
                + orderBy(pageLink, CALCULATED_FIELD_SORT_COLUMNS, "name", "cf.name"));
        bind(dataQuery, params);
        dataQuery.setFirstResult(pageLink.getPage() * pageLink.getPageSize());
        dataQuery.setMaxResults(pageLink.getPageSize());

        @SuppressWarnings("unchecked")
        List<Object[]> rows = dataQuery.getResultList();
        List<CalculatedFieldLedgerInfo> result = new ArrayList<>(rows.size());
        for (Object[] row : rows) {
            result.add(mapCalculatedField(row));
        }
        return toPageData(result, total, pageLink);
    }

    @Override
    public CalculatedFieldLedgerInfo findCalculatedField(UUID tenantId, UUID calculatedFieldId) throws ThingsboardException {
        Query query = em.createNativeQuery(CALCULATED_FIELD_SELECT + " WHERE cf.tenant_id = ? AND cf.id = ?");
        query.setParameter(1, tenantId);
        query.setParameter(2, calculatedFieldId);
        @SuppressWarnings("unchecked")
        List<Object[]> rows = query.getResultList();
        if (rows.isEmpty()) {
            throw new ThingsboardException("计算字段不存在", ThingsboardErrorCode.ITEM_NOT_FOUND);
        }
        return mapCalculatedField(rows.get(0));
    }

    private RuleChainMetaData loadMetaData(UUID tenantId, UUID ruleChainId) {
        return ruleChainService.loadRuleChainMetaData(TenantId.fromUUID(tenantId), new RuleChainId(ruleChainId));
    }

    private String buildRuleChainWhere(String tenantId, String type, Boolean root, PageLink pageLink,
                                       List<Object> params) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (tenantId != null && !tenantId.isBlank()) {
            where.append(" AND rc.tenant_id = ?");
            params.add(UUID.fromString(tenantId));
        }
        if (type != null && !type.isBlank()) {
            where.append(" AND rc.type = ?");
            params.add(type);
        }
        if (root != null) {
            where.append(" AND rc.root = ?");
            params.add(root);
        }
        String search = pageLink.getTextSearch();
        if (search != null && !search.isBlank()) {
            where.append(" AND (rc.name ILIKE ? OR rc.additional_info ILIKE ?)");
            String pattern = "%" + search + "%";
            params.add(pattern);
            params.add(pattern);
        }
        return where.toString();
    }

    private String buildCalculatedFieldWhere(String tenantId, String type, String entityType, PageLink pageLink,
                                             List<Object> params) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        if (tenantId != null && !tenantId.isBlank()) {
            where.append(" AND cf.tenant_id = ?");
            params.add(UUID.fromString(tenantId));
        }
        if (type != null && !type.isBlank()) {
            where.append(" AND cf.type = ?");
            params.add(type);
        }
        if (entityType != null && !entityType.isBlank()) {
            where.append(" AND cf.entity_type = ?");
            params.add(entityType);
        }
        String search = pageLink.getTextSearch();
        if (search != null && !search.isBlank()) {
            where.append(" AND (cf.name ILIKE ? OR COALESCE(d.name, a.name, dp.name, ap.name, c.title) ILIKE ?)");
            String pattern = "%" + search + "%";
            params.add(pattern);
            params.add(pattern);
        }
        return where.toString();
    }

    private void bind(Query query, List<Object> params) {
        for (int i = 0; i < params.size(); i++) {
            query.setParameter(i + 1, params.get(i));
        }
    }

    private String orderBy(PageLink pageLink, Map<String, String> columns, String defaultProperty,
                           String defaultColumn) {
        String property = defaultProperty;
        String direction = "ASC";
        SortOrder sortOrder = pageLink.getSortOrder();
        if (sortOrder != null && sortOrder.getProperty() != null) {
            String requested = sortOrder.getProperty();
            if (columns.containsKey(requested)) {
                property = requested;
            }
            if (sortOrder.getDirection() == SortOrder.Direction.DESC) {
                direction = "DESC";
            }
        }
        String column = columns.getOrDefault(property, defaultColumn);
        String idColumn = defaultColumn.startsWith("cf.") ? "cf.id" : "rc.id";
        return " ORDER BY " + column + " " + direction + ", " + idColumn + " ASC";
    }

    private RuleChainLedgerInfo mapRuleChain(Object[] row) {
        RuleChainLedgerInfo info = new RuleChainLedgerInfo();
        info.setId((UUID) row[0]);
        info.setTenantId((UUID) row[1]);
        info.setTenantTitle((String) row[2]);
        info.setWaterProjectId(extractText(row[3], "waterProjectId"));
        info.setName((String) row[4]);
        info.setType(row[5] != null ? row[5].toString() : null);
        info.setRoot(toBoolean(row[6]));
        info.setDebugMode(toBoolean(row[7]));
        info.setDescription(extractText(row[8], "description"));
        info.setCreatedTime(toLong(row[9]));
        info.setNodeCount(toLong(row[10]));
        return info;
    }

    private CalculatedFieldLedgerInfo mapCalculatedField(Object[] row) {
        CalculatedFieldLedgerInfo info = new CalculatedFieldLedgerInfo();
        info.setId((UUID) row[0]);
        info.setTenantId((UUID) row[1]);
        info.setTenantTitle((String) row[2]);
        info.setWaterProjectId(extractText(row[3], "waterProjectId"));
        info.setName((String) row[4]);
        info.setType(row[5] != null ? row[5].toString() : null);
        info.setEntityType(row[6] != null ? row[6].toString() : null);
        info.setEntityId((UUID) row[7]);
        info.setEntityName((String) row[8]);
        info.setCreatedTime(toLong(row[10]));

        JsonNode config = parseJson(row[9]);
        info.setConfiguration(config);
        if (config != null) {
            JsonNode output = config.path("output");
            if (output.isObject()) {
                info.setOutputType(text(output, "type"));
                info.setOutputName(text(output, "name"));
            }
            List<CalculatedFieldLedgerInfo.Reference> references = new ArrayList<>();
            collectReferences(config, "configuration", references);
            info.setReferences(references);
            info.setHasExternalRefs(!references.isEmpty());
        }
        return info;
    }

    private void collectReferences(JsonNode node, String path,
                                   List<CalculatedFieldLedgerInfo.Reference> references) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                if ("refEntityId".equals(entry.getKey()) && entry.getValue().isObject()) {
                    String entityId = text(entry.getValue(), "id");
                    if (entityId != null) {
                        references.add(new CalculatedFieldLedgerInfo.Reference(
                                path + "." + entry.getKey(), entityId));
                    }
                } else {
                    collectReferences(entry.getValue(), path + "." + entry.getKey(), references);
                }
            });
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                collectReferences(node.get(i), path + "[" + i + "]", references);
            }
        }
    }

    private JsonNode parseJson(Object value) {
        if (value == null || value.toString().isBlank()) {
            return null;
        }
        try {
            return JacksonUtil.toJsonNode(value.toString());
        } catch (Exception e) {
            return null;
        }
    }

    private String extractText(Object json, String field) {
        JsonNode node = parseJson(json);
        return node != null ? text(node, field) : null;
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && !value.isNull() ? value.asText() : null;
    }

    private boolean toBoolean(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        return value != null && Boolean.parseBoolean(value.toString());
    }

    private long toLong(Object value) {
        if (value == null) {
            return 0;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        return Long.parseLong(value.toString());
    }

    private <T> PageData<T> toPageData(List<T> data, long total, PageLink pageLink) {
        int pageSize = pageLink.getPageSize();
        int totalPages = pageSize > 0 ? (int) ((total + pageSize - 1) / pageSize) : 0;
        boolean hasNext = pageLink.getPage() + 1 < totalPages;
        return new PageData<>(data, totalPages, total, hasNext);
    }
}
