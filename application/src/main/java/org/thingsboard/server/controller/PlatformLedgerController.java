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
package org.thingsboard.server.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.page.SortOrder;
import org.thingsboard.server.common.data.platform.ledger.CalculatedFieldLedgerInfo;
import org.thingsboard.server.common.data.platform.ledger.RuleChainCheckResult;
import org.thingsboard.server.common.data.platform.ledger.RuleChainLedgerInfo;
import org.thingsboard.server.service.platform.PlatformLedgerService;

import java.util.UUID;

/**
 * 平台管理员跨区域配置台账。
 */
@RestController
@RequestMapping("/api/platform/ledger")
@RequiredArgsConstructor
public class PlatformLedgerController extends BaseController {

    private final PlatformLedgerService platformLedgerService;

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @GetMapping("/ruleChains")
    public PageData<RuleChainLedgerInfo> getRuleChains(
            @RequestParam int pageSize,
            @RequestParam int page,
            @RequestParam(required = false) String tenantId,
            @RequestParam(required = false) String ruleChainType,
            @RequestParam(required = false) Boolean root,
            @RequestParam(required = false) String textSearch,
            @RequestParam(required = false) String sortProperty,
            @RequestParam(required = false) String sortOrder) {
        return platformLedgerService.findRuleChains(tenantId, ruleChainType, root,
                toPageLink(pageSize, page, textSearch, sortProperty, sortOrder));
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @GetMapping("/ruleChains/{tenantId}/{ruleChainId}")
    public RuleChainLedgerInfo getRuleChain(@PathVariable String tenantId,
                                            @PathVariable String ruleChainId) throws ThingsboardException {
        return platformLedgerService.findRuleChain(toUUID(tenantId), toUUID(ruleChainId));
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @GetMapping("/ruleChains/{tenantId}/{ruleChainId}/check")
    public RuleChainCheckResult checkRuleChain(@PathVariable String tenantId,
                                               @PathVariable String ruleChainId) throws ThingsboardException {
        return platformLedgerService.checkRuleChain(toUUID(tenantId), toUUID(ruleChainId));
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @GetMapping("/calculatedFields")
    public PageData<CalculatedFieldLedgerInfo> getCalculatedFields(
            @RequestParam int pageSize,
            @RequestParam int page,
            @RequestParam(required = false) String tenantId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String textSearch,
            @RequestParam(required = false) String sortProperty,
            @RequestParam(required = false) String sortOrder) {
        return platformLedgerService.findCalculatedFields(tenantId, type, entityType,
                toPageLink(pageSize, page, textSearch, sortProperty, sortOrder));
    }

    @PreAuthorize("hasAuthority('SYS_ADMIN')")
    @GetMapping("/calculatedFields/{tenantId}/{calculatedFieldId}")
    public CalculatedFieldLedgerInfo getCalculatedField(@PathVariable String tenantId,
                                                        @PathVariable String calculatedFieldId) throws ThingsboardException {
        return platformLedgerService.findCalculatedField(toUUID(tenantId), toUUID(calculatedFieldId));
    }

    private PageLink toPageLink(int pageSize, int page, String textSearch, String sortProperty, String sortOrder) {
        SortOrder order = null;
        if (sortProperty != null && !sortProperty.isBlank()) {
            SortOrder.Direction direction = "DESC".equalsIgnoreCase(sortOrder)
                    ? SortOrder.Direction.DESC : SortOrder.Direction.ASC;
            order = new SortOrder(sortProperty, direction);
        }
        return new PageLink(pageSize, page, textSearch, order);
    }
}
