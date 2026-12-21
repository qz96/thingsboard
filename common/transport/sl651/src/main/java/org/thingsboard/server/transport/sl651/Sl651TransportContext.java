/*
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
package org.thingsboard.server.transport.sl651;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.thingsboard.server.common.stats.StatsFactory;
import org.thingsboard.server.common.transport.TransportContext;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

/**
 * SL651 传输上下文。
 *
 * 继承 {@link TransportContext} 获取 TB 传输层基础设施（TransportService、执行器、缓存、限流等）。
 * 后续 M2 将基于 {@link #getTransportService()} 完成设备凭据校验、session 注册与遥测/属性上行。
 */
@Slf4j
@Component
public class Sl651TransportContext extends TransportContext {

    /** 设备凭据 token 前缀：token = tokenPrefix + 遥测站 BCD10 位站码，避免不同协议站码在全局命名空间撞码 */
    @Value("${transport.sl651.token_prefix:sl651}")
    private String tokenPrefix;

    /**
     * 要素映射提供者（可选注入）。
     * 单体内嵌模式由 application 模块提供 DB 实现（直查 sl_element_mapping 表）；
     * 未提供时遥测键保持原始标识符（如 FF97），由规则链自行翻译。
     */
    @Autowired(required = false)
    private Sl651ElementMappingProvider elementMappingProvider;

    /**
     * 站码映射与鉴权信息提供者（可选注入）。
     * 单体内嵌模式由 application 模块提供 DB 实现；独立 transport 部署时为 null，只能走 legacy。
     */
    @Autowired(required = false)
    private Sl651StationService stationService;

    /** TB 指标工厂（可选）：存在时把 SL651 固定基数计数器桥接到 TB 指标体系 */
    @Autowired(required = false)
    private StatsFactory statsFactory;

    @Value("${transport.sl651.auth.mode:legacy}")
    private String authMode;

    @Value("${transport.sl651.auth.legacy_window_end:}")
    private String legacyWindowEnd;

    @Value("${transport.sl651.auth.password.pepper:}")
    private String passwordPepper;

    @Value("${transport.sl651.auth.lockout.failures:5}")
    private int authLockoutFailures;

    @Value("${transport.sl651.auth.lockout.window_ms:300000}")
    private long authLockoutWindowMs;

    @Value("${transport.sl651.auth.ip_allowlist.enabled:false}")
    private boolean ipAllowlistEnabled;

    @Value("${transport.sl651.session.conflict:reject}")
    private String sessionConflict;

    @Value("${transport.sl651.rawframe.store:false}")
    private boolean rawFrameStore;

    @Value("${transport.sl651.rpc.match-mode:legacy-function}")
    private String rpcMatchMode;

    @Value("${transport.sl651.rpc.window.enabled:false}")
    private boolean rpcWindowEnabled;

    @Value("${transport.sl651.rpc.window-ms:5000}")
    private long rpcWindowMs;

    @Value("${transport.sl651.rpc.window.freshness-ms:300000}")
    private long rpcWindowFreshnessMs;

    @Value("${transport.sl651.rpc.serialize-non-echo:false}")
    private boolean rpcSerializeNonEcho;

    /** 下行 RPC 响应等待时间（毫秒）：超过后上报 TIMEOUT，由 core 决定是否重试 */
    @Value("${transport.sl651.rpc.timeout-ms:15000}")
    private long rpcTimeoutMs;

    /** TIMEOUT 上报的最小间隔（毫秒）：防止核心重试后立即再次超时造成紧循环 */
    @Value("${transport.sl651.rpc.retry.min-interval-ms:1000}")
    private long rpcRetryMinIntervalMs;

    /** 剩余寿命保护窗口（毫秒）：RPC 剩余寿命不超过该值时上报 EXPIRED 而非 TIMEOUT，不触发重试 */
    @Value("${transport.sl651.rpc.retry.expire-guard-ms:500}")
    private long rpcRetryExpireGuardMs;

    /** 调试开关：为 true 时对非持久化 RPC 也上报 SENT，便于观察状态流转 */
    @Value("${transport.sl651.rpc.report-sent:false}")
    private boolean rpcReportSent;

    // ==================== 与 TB 核心 actors.rpc.* 对齐（只读，用于校验与启动日志） ====================

    /** 核心 RPC 重试上限：重试次数由 core 控制，transport 只负责上报 TIMEOUT/EXPIRED */
    @Value("${actors.rpc.max_retries:5}")
    private int actorsRpcMaxRetries;

    @Value("${actors.rpc.submit_strategy:BURST}")
    private String actorsRpcSubmitStrategy;

    /** SL651 transport 是否启用：用于决定 RPC 策略冲突是拒绝启动还是仅告警 */
    @Value("${transport.sl651.enabled:true}")
    private boolean transportEnabled;

    /** 控制类命令重放指纹缓存 TTL（毫秒）；0 表示关闭重放防护 */
    @Value("${transport.sl651.replay.cache-ttl-ms:300000}")
    private long replayCacheTtlMs;

    // ==================== 协议追踪 ====================

    @Value("${transport.sl651.trace.enabled:false}")
    private boolean traceEnabled;

    @Value("${transport.sl651.trace.sample-rate:0.1}")
    private double traceSampleRate;

    @Value("${transport.sl651.trace.max-frames-total:100000}")
    private int traceMaxFramesTotal;

    @Value("${transport.sl651.trace.max-frames-per-station:100}")
    private int traceMaxFramesPerStation;

    @Value("${transport.sl651.trace.max-bytes:67108864}")
    private long traceMaxBytes;

    @Value("${transport.sl651.trace.retention-ms:600000}")
    private long traceRetentionMs;

    private final Sl651SessionRegistry sessionRegistry = new Sl651SessionRegistry();
    private volatile Sl651AuthFailureTracker authFailureTracker =
            new Sl651AuthFailureTracker(5, 300000);
    private volatile Sl651ReplayGuard replayGuard = new Sl651ReplayGuard(300000);
    private volatile Sl651TraceBuffer traceBuffer = new Sl651TraceBuffer(false, 100000, 100, 67108864, 600000, 0.1);
    private volatile Sl651Metrics metrics = new Sl651Metrics(null);

    @PostConstruct
    public void initSl651Auth() {
        authFailureTracker = new Sl651AuthFailureTracker(authLockoutFailures, authLockoutWindowMs);
        replayGuard = new Sl651ReplayGuard(replayCacheTtlMs);
        traceBuffer = new Sl651TraceBuffer(traceEnabled, traceMaxFramesTotal, traceMaxFramesPerStation,
                traceMaxBytes, traceRetentionMs, traceSampleRate);
        metrics = new Sl651Metrics(statsFactory);
        if (statsFactory != null) {
            statsFactory.createGauge("sl651", "trace.dropped", traceBuffer, Sl651TraceBuffer::getDroppedCount);
        }
        validateConfig();
        if (isLegacyMode() && (legacyWindowEnd == null || legacyWindowEnd.isBlank())) {
            log.warn("SL651 legacy 认证窗口未设置结束时间，建议尽快配置 transport.sl651.auth.legacy_window_end");
        }
    }

    private void validateConfig() {
        String auth = authMode == null ? "" : authMode.trim().toLowerCase();
        if (!auth.equals("legacy") && !auth.equals("enforce")) {
            throw new IllegalStateException("transport.sl651.auth.mode 只能是 legacy 或 enforce，当前: " + authMode);
        }
        String match = rpcMatchMode == null ? "" : rpcMatchMode.trim().toLowerCase();
        if (!match.equals("legacy-function") && !match.equals("serial") && !match.equals("mixed")) {
            throw new IllegalStateException("transport.sl651.rpc.match-mode 只能是 legacy-function、serial 或 mixed，当前: " + rpcMatchMode);
        }
        if (rpcWindowEnabled && !match.equals("mixed")) {
            throw new IllegalStateException("transport.sl651.rpc.window.enabled=true 只允许与 match-mode=mixed 组合");
        }
        if (rpcWindowEnabled && !rpcSerializeNonEcho) {
            throw new IllegalStateException("窗口匹配必须同时开启 transport.sl651.rpc.serialize-non-echo=true");
        }
        String conflict = sessionConflict == null ? "" : sessionConflict.trim().toLowerCase();
        if (!conflict.equals("reject") && !conflict.equals("replace")) {
            throw new IllegalStateException("transport.sl651.session.conflict 只能是 reject 或 replace，当前: " + sessionConflict);
        }
        if (isAuthEnforce() && (passwordPepper == null || passwordPepper.isBlank())) {
            throw new IllegalStateException("SL651 auth.mode=enforce 必须配置 transport.sl651.auth.password.pepper");
        }
        if (isAuthEnforce() && stationService == null) {
            throw new IllegalStateException("SL651 auth.mode=enforce 必须注入 Sl651StationService");
        }
        if (rpcTimeoutMs <= 0) {
            throw new IllegalStateException("transport.sl651.rpc.timeout-ms 必须为正数，当前: " + rpcTimeoutMs);
        }
        if (rpcRetryMinIntervalMs < 0) {
            throw new IllegalStateException("transport.sl651.rpc.retry.min-interval-ms 不能为负数，当前: " + rpcRetryMinIntervalMs);
        }
        if (rpcRetryExpireGuardMs < 0) {
            throw new IllegalStateException("transport.sl651.rpc.retry.expire-guard-ms 不能为负数，当前: " + rpcRetryExpireGuardMs);
        }
        if (replayCacheTtlMs < 0) {
            throw new IllegalStateException("transport.sl651.replay.cache-ttl-ms 不能为负数，当前: " + replayCacheTtlMs);
        }
        if (traceSampleRate < 0 || traceSampleRate > 1) {
            throw new IllegalStateException("transport.sl651.trace.sample-rate 必须在 0~1 之间，当前: " + traceSampleRate);
        }
        if (traceMaxFramesTotal < 0 || traceMaxFramesPerStation < 0 || traceMaxBytes < 0 || traceRetentionMs < 0) {
            throw new IllegalStateException("transport.sl651.trace.* 的帧数/内存/保留时长上限不能为负数");
        }
        // 对齐检查：过期保护窗口不得吞掉全部超时，否则核心重试永远不会发生
        if (rpcRetryExpireGuardMs >= rpcTimeoutMs) {
            log.warn("transport.sl651.rpc.retry.expire-guard-ms({}) >= timeout-ms({})，"
                            + "所有超时会直接判定为 EXPIRED，核心重试不会发生",
                    rpcRetryExpireGuardMs, rpcTimeoutMs);
        }
        // 重试只有一个 owner：core 按 actors.rpc.max_retries 与 msg.retries 重发；transport 仅上报 TIMEOUT
        log.info("SL651 RPC 对齐: 重试上限={}（actors.rpc.max_retries）, submit_strategy={}, "
                        + "投递等待={}ms, TIMEOUT 最小间隔={}ms, 过期保护={}ms",
                actorsRpcMaxRetries, actorsRpcSubmitStrategy,
                rpcTimeoutMs, rpcRetryMinIntervalMs, rpcRetryExpireGuardMs);
        // 串行化只能有一个 owner：选定方案二（transport 站级串行），core 必须 BURST。
        // 因为 SL651 不逐命令上报 DELIVERED，core 的 SEQUENTIAL_* 策略依赖 DELIVERED 推进，会挂起队列。
        String strategy = actorsRpcSubmitStrategy == null ? ""
                : actorsRpcSubmitStrategy.trim().toUpperCase(java.util.Locale.ROOT);
        if (!strategy.equals("BURST")) {
            String message = "SL651 采用 transport 站级串行（方案二），要求 actors.rpc.submit_strategy=BURST，当前="
                    + actorsRpcSubmitStrategy;
            if (transportEnabled) {
                throw new IllegalStateException(message + "；两者不可同时生效");
            }
            log.warn("{}（transport.sl651.enabled=false，仅告警）", message);
        }
    }

    public Sl651StationService getStationService() {
        return stationService;
    }

    public boolean isAuthEnforce() {
        return "enforce".equalsIgnoreCase(authMode);
    }

    public boolean isLegacyMode() {
        return !isAuthEnforce();
    }

    /**
     * legacy 窗口是否仍开放：legacy 模式且未到结束时间；未配置结束时间视为开放（迁移期）。
     */
    public boolean isLegacyWindowOpen() {
        if (!isLegacyMode()) {
            return false;
        }
        if (legacyWindowEnd == null || legacyWindowEnd.isBlank()) {
            return true;
        }
        try {
            Instant end;
            String value = legacyWindowEnd.trim();
            try {
                end = Instant.parse(value);
            } catch (DateTimeParseException e) {
                end = OffsetDateTime.parse(value).toInstant();
            }
            return Instant.now().isBefore(end);
        } catch (DateTimeParseException e) {
            log.error("无法解析 transport.sl651.auth.legacy_window_end={}，按窗口关闭处理", legacyWindowEnd);
            return false;
        }
    }

    public String getPasswordPepper() {
        return passwordPepper;
    }

    public boolean isIpAllowlistEnabled() {
        return ipAllowlistEnabled;
    }

    public Sl651AuthFailureTracker getAuthFailureTracker() {
        return authFailureTracker;
    }

    public Sl651SessionRegistry getSessionRegistry() {
        return sessionRegistry;
    }

    public boolean isReplaceOnConflict() {
        return "replace".equalsIgnoreCase(sessionConflict);
    }

    /**
     * 迁移期保留功能码兜底匹配；enforce 模式只接受「流水号 + 功能码」。
     */
    public boolean isLegacyMatchFallbackEnabled() {
        return "legacy-function".equalsIgnoreCase(rpcMatchMode);
    }

    public boolean isWindowMatchEnabled() {
        return rpcWindowEnabled;
    }

    public long getRpcWindowMs() {
        return rpcWindowMs;
    }

    public long getRpcWindowFreshnessMs() {
        return rpcWindowFreshnessMs;
    }

    public boolean isSerializeNonEcho() {
        return rpcSerializeNonEcho;
    }

    public long getRpcTimeoutMs() {
        return rpcTimeoutMs;
    }

    public long getRpcRetryMinIntervalMs() {
        return rpcRetryMinIntervalMs;
    }

    public long getRpcRetryExpireGuardMs() {
        return rpcRetryExpireGuardMs;
    }

    public boolean isRpcReportSent() {
        return rpcReportSent;
    }

    public Sl651ReplayGuard getReplayGuard() {
        return replayGuard;
    }

    public Sl651TraceBuffer getTraceBuffer() {
        return traceBuffer;
    }

    public Sl651Metrics getMetrics() {
        return metrics;
    }

    public boolean isRawFrameStoreEnabled() {
        return rawFrameStore;
    }

    /**
     * 遥测键模式：dual（默认，原始标识符键 + 表映射业务键）/ mapped（仅业务键）/ raw（仅原始键）。
     * 见 {@link Sl651KvBuilder.KeyMode}——同一份代码可切换三种架构取舍，切换零成本。
     */
    @Value("${transport.sl651.keys.mode:dual}")
    private String keysMode;

    public String getTokenPrefix() {
        return tokenPrefix;
    }

    public Sl651ElementMappingProvider getElementMappingProvider() {
        return elementMappingProvider;
    }

    public Sl651KvBuilder.KeyMode getKeysMode() {
        return Sl651KvBuilder.KeyMode.fromConfig(keysMode);
    }

    // ==================== 确认帧（应答）配置 ====================

    /** 是否对上行帧回确认帧 */
    @Value("${transport.sl651.ack.enabled:true}")
    private boolean ackEnabled;

    /** 确认帧结束符（十六进制）：04=EOT 传输结束；1B=ESC 要求终端保持在线 */
    @Value("${transport.sl651.ack.terminator:04}")
    private String ackTerminator;

    /** 不应答的功能码（十六进制，逗号分隔），默认排除链路维持报 2F */
    @Value("${transport.sl651.ack.exclude_function_codes:2F}")
    private String ackExcludeFunctionCodes;

    private volatile java.util.Set<Integer> parsedExcludedCodes;

    /**
     * 是否需要对该帧应答。
     *
     * 依据 SL651-2016 6.3.2.1：中心站「接收报文正确」才响应确认；接收无效则不响应，
     * 由终端自行超时重发（最多 2 次）。因此解析失败或 CRC 不符的帧一律不应答，
     * 也不能上报——这是坏帧过滤的唯一判定入口。
     */
    public boolean shouldAck(SL651Frame frame) {
        if (!ackEnabled || frame == null || !frame.isValid() || !frame.isCrcValid()) {
            return false;
        }
        return !getExcludedFunctionCodes().contains(frame.getFunctionCode());
    }

    /**
     * 构造确认帧（布局见 {@link Sl651AckEncoder}）。
     */
    public byte[] buildAck(SL651Frame frame) {
        return Sl651AckEncoder.buildAck(frame, java.time.ZonedDateTime.now(java.time.ZoneOffset.ofHours(8)),
                getAckTerminatorByte());
    }

    public byte getAckTerminatorByte() {
        try {
            return (byte) Integer.parseInt(ackTerminator.trim(), 16);
        } catch (Exception e) {
            return Sl651AckEncoder.DEFAULT_TERMINATOR;
        }
    }

    private java.util.Set<Integer> getExcludedFunctionCodes() {
        java.util.Set<Integer> cached = parsedExcludedCodes;
        if (cached != null) {
            return cached;
        }
        java.util.Set<Integer> codes = new java.util.HashSet<>();
        if (ackExcludeFunctionCodes != null) {
            for (String raw : ackExcludeFunctionCodes.split(",")) {
                String s = raw.trim();
                if (s.isEmpty()) {
                    continue;
                }
                try {
                    codes.add(Integer.parseInt(s, 16));
                } catch (NumberFormatException ignore) {
                    // 配置写错时忽略该项，不影响其它功能码
                }
            }
        }
        parsedExcludedCodes = codes;
        return codes;
    }

    /**
     * 创建 SL651 解析器。
     *
     * 配置与生产网关、golden-case 测试保持一致（SL651GoldenCaseTest）：
     *  - 宽松结构校验（部分终端长度字段不规范）；
     *  - CRC 校验开启，大端序（SL651-2016 表20：高字节在前——解析器默认 little 是错的，必须显式 big）；
     *  - 不做长度字段强校验、允许非标准起始/结束符。
     */
    public SL651Parser createParser() {
        return new SL651Parser(false, true, false, true, "big");
    }

}