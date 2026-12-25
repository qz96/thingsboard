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
package org.thingsboard.server.service.security.auth.iotbridge;

import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.thingsboard.common.util.JacksonUtil;
import org.thingsboard.server.common.data.Tenant;
import org.thingsboard.server.common.data.User;
import org.thingsboard.server.common.data.audit.ActionType;
import org.thingsboard.server.common.data.exception.ThingsboardErrorCode;
import org.thingsboard.server.common.data.exception.ThingsboardException;
import org.thingsboard.server.common.data.id.TenantId;
import org.thingsboard.server.common.data.id.UserId;
import org.thingsboard.server.common.data.security.Authority;
import org.thingsboard.server.common.data.security.UserCredentials;
import org.thingsboard.server.dao.sso.SsoAccountDao;
import org.thingsboard.server.dao.tenant.TenantService;
import org.thingsboard.server.dao.user.UserService;
import org.thingsboard.server.queue.util.TbCoreComponent;
import org.thingsboard.server.service.entitiy.TbLogEntityActionService;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Idempotent provisioning of IoT platform accounts from a verified water platform assertion.
 * <p>
 * Model (v2):
 * <ul>
 *   <li>One <b>project</b> (assertion {@code projectId}) = one tenant. The tenant title is {@code projectName}.</li>
 *   <li>One <b>(waterUserId, projectId)</b> pair = one IoT account, tracked in {@code tb_sso_account}.</li>
 *   <li>Assertion {@code roles} contains {@code PROJECT_ADMIN} -&gt; {@link Authority#TENANT_ADMIN},
 *       otherwise {@link Authority#TENANT_VIEWER} (read only).</li>
 *   <li>Multiple tenant administrators per tenant are allowed (one per {@code PROJECT_ADMIN} account).
 *       Each account's role is derived only from its own assertion, so there are no cross-account side effects.</li>
 *   <li>Last-admin protection: an administrator is never demoted when he is the only one left, even if the
 *       assertion no longer carries {@code PROJECT_ADMIN} (prevents an unmanageable region).</li>
 * </ul>
 */
@Service
@TbCoreComponent
@Slf4j
@RequiredArgsConstructor
public class IoTProvisionService {

    public static final String WATER_USER_ID = "waterUserId";
    public static final String WATER_PROJECT_ID = "waterProjectId";
    public static final String WATER_EMAIL = "waterEmail";
    public static final String WATER_ORG_ID = "waterOrgId";
    public static final String WATER_AREA_ID = "waterAreaId";

    public static final String ROLE_PROJECT_ADMIN = "PROJECT_ADMIN";

    /** 定时任务调度机器账号在排水侧的固定用户 ID，每个项目租户下各映射一个 TENANT_ADMIN 账号。 */
    public static final String SCHEDULER_WATER_USER_ID = "svc-scheduler";

    private static final String LOGIN_PREFIX = "sso-";
    private static final String LOGIN_DOMAIN_SUFFIX = ".iot";
    /** SSO 账号首次开通时使用的统一初始密码，用户登录后可通过“修改密码”自行更改。 */
    private static final String SSO_DEFAULT_PASSWORD = "VPQwjz159";
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$");
    private static final Pattern UNSAFE_CHARS = Pattern.compile("[^a-z0-9-]");

    private final TenantService tenantService;
    private final UserService userService;
    private final SsoAccountDao ssoAccountDao;
    private final TbLogEntityActionService logEntityActionService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final org.thingsboard.server.service.install.InstallScripts installScripts;
    private final org.thingsboard.server.dao.rule.RuleChainService ruleChainService;
    private final org.thingsboard.server.service.entitiy.tenant.TbTenantService tbTenantService;

    /**
     * Ensures the project tenant and the account exist, and keeps the account role in sync with the assertion.
     */
    public synchronized ProvisionResult ensureAccount(Claims claims) throws ThingsboardException {
        return doEnsureAccount(
                trimToNull(claims.getSubject()),
                trimToNull(readTopClaim(claims, "projectId")),
                trimToNull(readTopClaim(claims, "projectName")),
                readRoles(claims),
                trimToNull(readProfileClaim(claims, "login")),
                trimToNull(readProfileClaim(claims, "userName")),
                trimToNull(readProfileClaim(claims, "firstName")),
                trimToNull(readProfileClaim(claims, "jobNumber")),
                trimToNull(readTopClaim(claims, WATER_ORG_ID)),
                trimToNull(readTopClaim(claims, WATER_AREA_ID)));
    }

    /**
     * 确保指定项目租户下存在调度机器账号（svc-scheduler -> sso-svc-scheduler@&lt;projectId&gt;.iot，TENANT_ADMIN），
     * 供定时任务 API 密钥管理使用。仅要求账号存在，不创建租户；调用方需先确认项目租户已开通。
     */
    public ProvisionResult ensureSchedulerAccount(String projectId, String projectName) throws ThingsboardException {
        return doEnsureAccount(SCHEDULER_WATER_USER_ID, projectId,
                projectName != null && !projectName.isBlank() ? projectName : "Scheduler Project " + projectId,
                List.of(ROLE_PROJECT_ADMIN), null, null, null, null, null, null);
    }

    private synchronized ProvisionResult doEnsureAccount(String waterUserId, String projectId, String projectName,
                                                         List<String> roles, String waterLogin, String userName,
                                                         String firstName, String jobNumber, String orgId,
                                                         String areaId) throws ThingsboardException {
        if (waterUserId == null) {
            throw new ThingsboardException("Assertion subject (water user id) is missing", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (projectId == null) {
            throw new ThingsboardException("Assertion projectId is missing", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (waterLogin != null && !EMAIL_PATTERN.matcher(waterLogin).matches()) {
            throw new ThingsboardException("Assertion profile.login is invalid", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (userName == null && projectName == null) {
            throw new ThingsboardException("Assertion projectName or profile.userName is missing", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }

        Authority targetAuthority = roles.stream().anyMatch(r -> ROLE_PROJECT_ADMIN.equalsIgnoreCase(r))
                ? Authority.TENANT_ADMIN : Authority.TENANT_VIEWER;

        String email = buildAccountLogin(waterLogin, waterUserId, projectId);
        UUID mappedUserId = ssoAccountDao.findUserId(waterUserId, projectId);

        // 先做重复邮箱归属校验，再建租户，避免校验失败时在库里留下空租户
        UUID existingByEmail = null;
        if (mappedUserId == null) {
            existingByEmail = ssoAccountDao.findUserIdByEmail(email.toLowerCase(Locale.ROOT));
            if (existingByEmail == null && waterLogin != null) {
                // 兼容本次改造前按 sso-{waterUserId}@{projectId}.iot 创建的历史账号
                existingByEmail = ssoAccountDao.findUserIdByEmail(buildLegacyAccountLogin(waterUserId, projectId));
            }
            if (existingByEmail != null) {
                UUID existingTenantId = ssoAccountDao.findTenantIdByUserId(existingByEmail);
                UUID projectTenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
                if (projectTenantId == null || !projectTenantId.equals(existingTenantId)) {
                    throw new ThingsboardException("同一邮箱只属于一个项目：" + email,
                            ThingsboardErrorCode.BAD_REQUEST_PARAMS);
                }
            }
        }

        Tenant tenant = resolveTenant(projectId, projectName != null ? projectName : userName, orgId, areaId);

        // 1. Existing mapping -> sync login email and role
        if (mappedUserId != null) {
            User existing = userService.findUserById(tenant.getId(), new UserId(mappedUserId));
            if (existing == null) {
                throw new ThingsboardException("SSO mapping points to a missing account [" + mappedUserId + "]",
                        ThingsboardErrorCode.GENERAL);
            }
            syncEmail(tenant.getId(), existing, waterLogin);
            syncRole(tenant, existing, targetAuthority, projectId, roles, waterUserId);
            ssoAccountDao.upsert(waterUserId, projectId, existing.getId().getId(), currentAuthority(existing).name());
            return new ProvisionResult(existing, tenant, false);
        }

        // 2. Account exists but mapping is missing (e.g. the mapping table was rebuilt) -> adopt it
        if (existingByEmail != null) {
            User existing = userService.findUserById(tenant.getId(), new UserId(existingByEmail));
            if (existing == null) {
                throw new ThingsboardException("同一邮箱只属于一个项目：" + email,
                        ThingsboardErrorCode.BAD_REQUEST_PARAMS);
            }
            String mappedWaterUserId = ssoAccountDao.findWaterUserIdByTbUserId(existing.getId().getId());
            if (mappedWaterUserId != null && !mappedWaterUserId.equals(waterUserId)) {
                // 同一邮箱在同一项目下已被另一个水务账号占用，避免撞 tb_sso_account 的 tb_user_id 唯一约束
                throw new ThingsboardException("同一邮箱只属于一个账号：" + email,
                        ThingsboardErrorCode.BAD_REQUEST_PARAMS);
            }
            ssoAccountDao.upsert(waterUserId, projectId, existing.getId().getId(), currentAuthority(existing).name());
            syncEmail(tenant.getId(), existing, waterLogin);
            syncRole(tenant, existing, targetAuthority, projectId, roles, waterUserId);
            return new ProvisionResult(existing, tenant, false);
        }

        // 3. Create a new account
        User user = new User();
        user.setTenantId(tenant.getId());
        user.setAuthority(targetAuthority);
        user.setEmail(email);
        user.setFirstName(firstName != null ? firstName : userName);
        var info = JacksonUtil.newObjectNode();
        info.put(WATER_USER_ID, waterUserId);
        info.put(WATER_PROJECT_ID, projectId);
        putIfPresent(info, WATER_EMAIL, waterLogin);
        putIfPresent(info, "jobNumber", jobNumber);
        putIfPresent(info, WATER_ORG_ID, orgId);
        putIfPresent(info, WATER_AREA_ID, areaId);
        user.setAdditionalInfo(info);
        try {
            user = userService.saveUser(tenant.getId(), user);
        } catch (Exception e) {
            // 多实例并发首次开户：另一实例可能已创建同邮箱账号，回查并复用以保证收敛
            UUID existingId = ssoAccountDao.findUserIdByEmail(email.toLowerCase(Locale.ROOT));
            if (existingId != null) {
                User existing = userService.findUserById(tenant.getId(), new UserId(existingId));
                if (existing != null) {
                    String mappedWaterUserId = ssoAccountDao.findWaterUserIdByTbUserId(existing.getId().getId());
                    if (mappedWaterUserId != null && !mappedWaterUserId.equals(waterUserId)) {
                        throw new ThingsboardException("同一邮箱只属于一个账号：" + email,
                                ThingsboardErrorCode.BAD_REQUEST_PARAMS);
                    }
                    ssoAccountDao.upsert(waterUserId, projectId, existing.getId().getId(), targetAuthority.name());
                    syncEmail(tenant.getId(), existing, waterLogin);
                    syncRole(tenant, existing, targetAuthority, projectId, roles, waterUserId);
                    log.info("[SSO] Account [{}] was created concurrently, reusing it", email);
                    return new ProvisionResult(existing, tenant, false);
                }
            }
            throw e;
        }

        ssoAccountDao.upsert(waterUserId, projectId, user.getId().getId(), targetAuthority.name());
        activateCredentials(tenant.getId(), user);

        log.info("[SSO] Created account [{}] as {} in project [{}] (tenant [{}])",
                email, targetAuthority, projectId, tenant.getTitle());
        return new ProvisionResult(user, tenant, true);
    }

    /**
     * 只读解析排水平台账号在物联网平台的登录用户名，不开户、不改任何数据。
     * 已开通账号返回真实邮箱；未开通时返回按规则将要使用的登录名。
     */
    public LoginNameResult resolveLoginName(Claims claims) throws ThingsboardException {
        String waterUserId = trimToNull(claims.getSubject());
        String projectId = trimToNull(readTopClaim(claims, "projectId"));
        String waterLogin = trimToNull(readProfileClaim(claims, "login"));
        if (waterUserId == null) {
            throw new ThingsboardException("Assertion subject (water user id) is missing", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (projectId == null) {
            throw new ThingsboardException("Assertion projectId is missing", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }
        if (waterLogin != null && !EMAIL_PATTERN.matcher(waterLogin).matches()) {
            throw new ThingsboardException("Assertion profile.login is invalid", ThingsboardErrorCode.BAD_REQUEST_PARAMS);
        }

        UUID tenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
        UUID mappedUserId = ssoAccountDao.findUserId(waterUserId, projectId);
        if (mappedUserId != null && tenantId != null) {
            User user = userService.findUserById(new TenantId(tenantId), new UserId(mappedUserId));
            if (user != null) {
                return new LoginNameResult(user.getEmail(), true);
            }
        }

        String loginName = buildAccountLogin(waterLogin, waterUserId, projectId);
        boolean exists = false;
        if (tenantId != null) {
            UUID existingUserId = ssoAccountDao.findUserIdByEmail(loginName.toLowerCase(Locale.ROOT));
            if (existingUserId == null && waterLogin != null) {
                existingUserId = ssoAccountDao.findUserIdByEmail(buildLegacyAccountLogin(waterUserId, projectId));
            }
            if (existingUserId != null) {
                exists = userService.findUserById(new TenantId(tenantId), new UserId(existingUserId)) != null;
            }
        }
        return new LoginNameResult(loginName, exists);
    }

    private Tenant resolveTenant(String projectId, String title, String orgId, String areaId) {
        UUID tenantId = ssoAccountDao.findTenantIdByProjectId(projectId);
        if (tenantId != null) {
            Tenant tenant = tenantService.findTenantById(new TenantId(tenantId));
            if (tenant != null) {
                ensureRootRuleChain(tenant);
                return tenant;
            }
        }
        Tenant tenant = new Tenant();
        tenant.setTitle(title);
        var info = JacksonUtil.newObjectNode();
        info.put(WATER_PROJECT_ID, projectId);
        putIfPresent(info, WATER_ORG_ID, orgId);
        putIfPresent(info, WATER_AREA_ID, areaId);
        tenant.setAdditionalInfo(info);
        try {
            // 必须走标准租户创建服务：规则链/Edge 链/看板在 saveTenant 回调中先于默认设备、
            // 资产 profile 创建，保证租户 actor 首次 initRuleChains 时根规则链已存在；
            // 用单参 saveTenant 会导致 profile 等实体的生命周期消息先触发 actor 初始化，
            // rootChainActor 缓存为空，该租户设备 RPC 反控全部 504（No Root Chain）
            tenant = tbTenantService.save(tenant);
        } catch (Exception e) {
            // 多实例并发首次开户时，另一实例可能已创建同一 projectId 的租户：回查并复用
            UUID existingId = ssoAccountDao.findTenantIdByProjectId(projectId);
            if (existingId != null) {
                Tenant existing = tenantService.findTenantById(new TenantId(existingId));
                if (existing != null) {
                    log.info("[SSO] Tenant for project [{}] was created concurrently, reusing [{}]",
                            projectId, existing.getTitle());
                    ensureRootRuleChain(existing);
                    return existing;
                }
            }
            throw e instanceof RuntimeException re ? re : new RuntimeException(e);
        }
        ensureRootRuleChain(tenant);
        log.info("[SSO] Created tenant [{}] for project [{}]", tenant.getTitle(), projectId);
        return tenant;
    }

    /**
     * 确保项目租户已分配默认根规则链。SSO 开户直接 saveTenant 不走标准租户创建流程，
     * 缺根规则链会导致该租户设备 RPC 反控经规则引擎路由时报 "No Root Chain" 全部 504
     * （共享属性推送不走规则引擎，故仅 RPC 受影响）。存量租户在此处一并修复；规则链创建
     * 仅在缺失时执行，避免每次登录重复创建。
     */
    private void ensureRootRuleChain(Tenant tenant) {
        try {
            if (ruleChainService.getRootTenantRuleChain(tenant.getId()) == null) {
                installScripts.createDefaultRuleChains(tenant.getId());
                log.info("[SSO] Assigned default root rule chain to tenant [{}]", tenant.getTitle());
            }
        } catch (Exception e) {
            log.warn("[SSO] Failed to ensure root rule chain for tenant [{}]", tenant.getTitle(), e);
        }
    }

    private void syncRole(Tenant tenant, User user, Authority targetAuthority, String projectId, List<String> roles,
                          String waterUserId) {
        Authority current = currentAuthority(user);
        if (current == targetAuthority) {
            return;
        }

        if (targetAuthority == Authority.TENANT_ADMIN) {
            // Multiple administrators per tenant are allowed: every PROJECT_ADMIN account is promoted on its own
            // assertion, and no other account is touched. This keeps the sync free of cross-account side effects.
            ssoAccountDao.updateAuthority(user.getId().getId(), Authority.TENANT_ADMIN.name());
            user.setAuthority(Authority.TENANT_ADMIN);
            logEntityActionService.logEntityAction(tenant.getId(), user.getId(), user, ActionType.UPDATED, user,
                    "SSO role promotion: " + current + " -> TENANT_ADMIN (PROJECT_ADMIN granted)");
        } else {
            List<UUID> adminIds = ssoAccountDao.findUserIdsByAuthority(tenant.getId().getId(), Authority.TENANT_ADMIN.name());
            if (adminIds.size() <= 1 && adminIds.contains(user.getId().getId())) {
                log.warn("[SSO] Last admin protection: [{}] keeps TENANT_ADMIN although PROJECT_ADMIN is absent " +
                        "(tenant [{}], project [{}], roles {})", user.getEmail(), tenant.getTitle(), projectId, roles);
                return;
            }
            ssoAccountDao.updateAuthority(user.getId().getId(), Authority.TENANT_VIEWER.name());
            user.setAuthority(Authority.TENANT_VIEWER);
            logEntityActionService.logEntityAction(tenant.getId(), user.getId(), user, ActionType.UPDATED, user,
                    "SSO role demotion: " + current + " -> TENANT_VIEWER (PROJECT_ADMIN absent)");
        }
        log.info("[SSO] Role of [{}] in project [{}] changed: {} -> {}",
                user.getEmail(), projectId, current, targetAuthority);
    }

    /**
     * 把改造前自动生成的 {@code sso-...@....iot} 登录名迁移为排水平台的 waterEmail。
     * 仅迁移自动生成的登录名，不覆盖人工维护的邮箱；若目标邮箱已被其他账号占用则保留原登录名。
     */
    private void syncEmail(TenantId tenantId, User user, String waterEmail) {
        if (waterEmail == null || waterEmail.isBlank() || waterEmail.equalsIgnoreCase(user.getEmail())) {
            return;
        }
        String current = user.getEmail() != null ? user.getEmail() : "";
        if (!current.startsWith(LOGIN_PREFIX) || !current.endsWith(LOGIN_DOMAIN_SUFFIX)) {
            return;
        }
        UUID owner = ssoAccountDao.findUserIdByEmail(waterEmail.toLowerCase(Locale.ROOT));
        if (owner != null && !owner.equals(user.getId().getId())) {
            log.warn("[SSO] Cannot switch login of [{}] to water email [{}]: the email is already used by another account",
                    current, waterEmail);
            return;
        }
        user.setEmail(waterEmail);
        userService.saveUser(tenantId, user);
        log.info("[SSO] Login of account [{}] switched to water email [{}]", current, waterEmail);
    }

    private void activateCredentials(TenantId tenantId, User user) {
        try {
            UserCredentials credentials = userService.findUserCredentialsByUserId(tenantId, user.getId());
            if (credentials == null) {
                return;
            }
            // SSO 账号首次开通时统一使用初始密码，用户后续可通过“修改密码”功能自行修改。
            userService.activateUserCredentials(tenantId, credentials.getActivateToken(),
                    passwordEncoder.encode(SSO_DEFAULT_PASSWORD));
        } catch (Exception e) {
            log.warn("[SSO] Failed to activate credentials for [{}]: {}", user.getEmail(), e.getMessage());
        }
    }

    /**
     * 同步创建账号时生成登录名：优先使用排水平台断言中的 {@code profile.login}（waterEmail），
     * 没有时才回退到与真实邮箱解耦的 {@code sso-{waterUserId}@{projectId}.iot}。
     */
    static String buildAccountLogin(String waterEmail, String waterUserId, String projectId) {
        if (waterEmail != null && !waterEmail.isBlank()) {
            return waterEmail;
        }
        return buildLegacyAccountLogin(waterUserId, projectId);
    }

    static String buildLegacyAccountLogin(String waterUserId, String projectId) {
        String code = sanitize(projectId);
        if (code.isEmpty()) {
            code = "project";
        }
        return LOGIN_PREFIX + sanitize(waterUserId) + "@" + code + LOGIN_DOMAIN_SUFFIX;
    }

    private static String sanitize(String value) {
        String result = UNSAFE_CHARS.matcher(value.toLowerCase(Locale.ROOT)).replaceAll("-");
        result = result.replaceAll("-{2,}", "-");
        result = result.replaceAll("^-+", "").replaceAll("-+$", "");
        return result;
    }

    private static Authority currentAuthority(User user) {
        return user.getAuthority() != null ? user.getAuthority() : Authority.TENANT_VIEWER;
    }

    private static void putIfPresent(com.fasterxml.jackson.databind.node.ObjectNode node, String field, String value) {
        if (value != null && !value.isBlank()) {
            node.put(field, value);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @SuppressWarnings("unchecked")
    private static List<String> readRoles(Claims claims) {
        List<String> result = new ArrayList<>();
        Object raw = claims.get("roles");
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    Object code = map.get("code");
                    if (code == null) {
                        code = map.get("name");
                    }
                    if (code != null) {
                        result.add(stripRolePrefix(String.valueOf(code)));
                    }
                } else if (item != null) {
                    result.add(stripRolePrefix(String.valueOf(item)));
                }
            }
        } else if (raw instanceof String str) {
            for (String part : str.split(",")) {
                result.add(stripRolePrefix(part.trim()));
            }
        }
        return result;
    }

    private static String stripRolePrefix(String value) {
        return value.startsWith("ROLE_") ? value.substring("ROLE_".length()) : value;
    }

    private static String readTopClaim(Claims claims, String key) {
        Object value = claims.get(key);
        return value != null ? String.valueOf(value) : null;
    }

    @SuppressWarnings("unchecked")
    private static String readProfileClaim(Claims claims, String field) {
        Object profileObj = claims.get("profile");
        if (profileObj instanceof Map) {
            Object value = ((Map<String, Object>) profileObj).get(field);
            if (value != null) {
                return String.valueOf(value);
            }
        }
        Object flat = claims.get("profile." + field);
        return flat != null ? String.valueOf(flat) : null;
    }

    public record ProvisionResult(User user, Tenant tenant, boolean created) {
    }

    public record LoginNameResult(String loginName, boolean exists) {
    }

}
