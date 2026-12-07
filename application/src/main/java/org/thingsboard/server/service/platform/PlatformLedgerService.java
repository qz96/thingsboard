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

import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.page.PageData;
import org.thingsboard.server.common.data.page.PageLink;
import org.thingsboard.server.common.data.platform.ledger.CalculatedFieldLedgerInfo;
import org.thingsboard.server.common.data.platform.ledger.RuleChainCheckResult;
import org.thingsboard.server.common.data.platform.ledger.RuleChainLedgerInfo;

import java.util.UUID;

/**
 * 平台管理员跨区域配置台账查询。
 */
public interface PlatformLedgerService {

    PageData<RuleChainLedgerInfo> findRuleChains(String tenantId, String type, Boolean root,
                                                 PageLink pageLink);

    RuleChainLedgerInfo findRuleChain(UUID tenantId, UUID ruleChainId) throws ThingsboardException;

    RuleChainCheckResult checkRuleChain(UUID tenantId, UUID ruleChainId) throws ThingsboardException;

    PageData<CalculatedFieldLedgerInfo> findCalculatedFields(String tenantId, String type, String entityType,
                                                             PageLink pageLink);

    CalculatedFieldLedgerInfo findCalculatedField(UUID tenantId, UUID calculatedFieldId) throws ThingsboardException;
}
