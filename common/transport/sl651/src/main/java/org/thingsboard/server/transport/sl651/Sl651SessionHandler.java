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

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import lombok.extern.slf4j.Slf4j;
import org.thingsboard.server.common.data.DeviceTransportType;
import org.thingsboard.server.common.data.device.profile.Sl651DeviceProfileTransportConfiguration;
import org.thingsboard.server.common.data.rpc.RpcStatus;
import org.thingsboard.server.common.transport.SessionMsgListener;
import org.thingsboard.server.common.transport.TransportService;
import org.thingsboard.server.common.transport.TransportServiceCallback;
import org.thingsboard.server.common.transport.auth.SessionInfoCreator;
import org.thingsboard.server.common.transport.auth.ValidateDeviceCredentialsResponse;
import org.thingsboard.server.common.transport.service.TransportActivityManager;
import org.thingsboard.server.gen.transport.TransportProtos;

import static org.thingsboard.server.common.transport.service.DefaultTransportService.SESSION_EVENT_MSG_OPEN;

import java.net.InetSocketAddress;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SL651 会话处理器，实现 M2 上行链路：
 *
 * 1. 首帧到达后按站码解析 `sl651_station`（异步，避免阻塞 event loop），
 *    校验帧密码、IP 白名单与启用状态；
 * 2. 校验通过后用映射到的 TB ACCESS_TOKEN 调用
 *    {@link TransportService#process(DeviceTransportType, TransportProtos.ValidateDeviceTokenRequestMsg, TransportServiceCallback)}
 *    完成二次凭据校验；
 * 3. 校验通过后经 {@link SessionInfoCreator} 构建 SessionInfoProto，上报 SESSION_EVENT_MSG_OPEN
 *    并调用 {@link TransportService#registerAsyncSession(SessionInfoProto, SessionMsgListener)} 注册会话；
 * 4. 将 SL651 帧数据要素转换为 {@link TransportProtos.PostTelemetryMsg}，
 *    通过 {@link TransportService#process(TransportProtos.SessionInfoProto, TransportProtos.PostTelemetryMsg, TransportServiceCallback)} 上行遥测。
 *
 * 迁移期（auth.mode=legacy）仍允许 token = 前缀 + 站码 的旧模式；enforce 模式必须命中映射与密码。
 */
@Slf4j
public class Sl651SessionHandler extends SimpleChannelInboundHandler<SL651Frame> implements SessionMsgListener {

    private final Sl651TransportContext context;
    private final TransportService transportService;

    private final String address;

    private volatile String stationCode;
    private volatile int echoCapable;
    private volatile boolean legacyAuth;
    private volatile SL651Frame authFrame;

    private volatile TransportProtos.SessionInfoProto sessionInfo;
    private final AtomicBoolean authPending = new AtomicBoolean(false);
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final Deque<SL651Frame> pendingFrames = new ConcurrentLinkedDeque<>();

    private final Sl651CommandEncoder commandEncoder = new Sl651CommandEncoder();
    private final AtomicInteger serialCounter = new AtomicInteger(0);
    private Sl651CommandEncoder.Header lastHeader;
    /** pending 主键为 requestId：core 重试沿用同一 requestId，便于去重与替换 */
    private final Map<Integer, PendingRpc> pendingByRequestId = new ConcurrentHashMap<>();
    /** 帧内串号到 requestId 的索引，串号每次下发（含重试）重新分配 */
    private final Map<Integer, Integer> serialToRequestId = new ConcurrentHashMap<>();
    private static final ZoneOffset SL651_ZONE = ZoneOffset.ofHours(8);

    private volatile Sl651DeviceProfileTransportConfiguration profileConfig = new Sl651DeviceProfileTransportConfiguration();
    private InetSocketAddress inetAddress;
    /** 当前连接的上下文（用于回写确认帧）；handler 每连接一份，非共享 */
    private volatile ChannelHandlerContext channelCtx;

    public Sl651SessionHandler(Sl651TransportContext context, String address) {
        this.context = context;
        this.transportService = context.getTransportService();
        this.address = address;
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        doDisconnect();
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, SL651Frame frame) {
        this.channelCtx = ctx;

        // 坏帧不响应、不上报：结构不合法或 CRC 不符均视为「接收无效」，
        // 按 SL651-2016 6.3.2.1 不做任何应答，由终端自行超时重发（最多 2 次）。
        if (!frame.isValid() || !frame.isCrcValid()) {
            log.debug("[{}] 丢弃无效帧: {}", address, frame.getMsg());
            context.getTraceBuffer().record(frame.getTelemetryStationAddressString(), "UL",
                    frame.getFunctionCode(), frame.getSerialNumber(), frame.getRawFrame(), "invalid");
            return;
        }

        // 记录最近一次上行帧头，作为下行命令的回程寻址信息
        String station = frame.getTelemetryStationAddressString();
        if (sessionInfo == null) {
            if (stationCode == null) {
                stationCode = station;
                authFrame = frame;
            } else if (!stationCode.equals(station)) {
                log.warn("[{}] 同一连接出现不同站码 {} / {}，丢弃", address, stationCode, station);
                return;
            }
            lastHeader = new Sl651CommandEncoder.Header(frame.getCenterStationAddress(),
                    frame.getTelemetryStationAddress(), frame.getPassword());
            pendingFrames.addLast(frame);
            context.getTraceBuffer().record(station, "UL", frame.getFunctionCode(), frame.getSerialNumber(),
                    frame.getRawFrame(), "auth");
            if (authPending.compareAndSet(false, true)) {
                validateAndConnect(station);
            }
            return;
        }
        if (!station.equals(stationCode)) {
            log.warn("[{}] 连接已绑定站码 {}，忽略站码 {} 的帧", address, stationCode, station);
            return;
        }
        lastHeader = new Sl651CommandEncoder.Header(frame.getCenterStationAddress(),
                frame.getTelemetryStationAddress(), frame.getPassword());
        processFrame(frame);
        // M4：尝试把该帧对应到待回复的下行 RPC
        String matchedBy = completeRpcIfMatched(frame);
        recordMatchMetric(station, matchedBy);
        context.getTraceBuffer().record(station, "UL", frame.getFunctionCode(), frame.getSerialNumber(),
                frame.getRawFrame(), matchedBy == null ? "unmatched" : matchedBy);
    }

    private void recordMatchMetric(String station, String matchedBy) {
        if (matchedBy == null) {
            context.getMetrics().increment(Sl651Metrics.UNMATCHED_FRAMES);
            context.getMetrics().onStationAnomaly(station, false);
        } else if ("serial".equals(matchedBy)) {
            context.getMetrics().increment(Sl651Metrics.MATCH_SERIAL);
        } else if ("window".equals(matchedBy)) {
            context.getMetrics().increment(Sl651Metrics.MATCH_WINDOW);
        } else {
            context.getMetrics().increment(Sl651Metrics.MATCH_FUNCTION);
        }
    }

    /**
     * 站码解析放到 transport executor，避免在 Netty event loop 上执行数据库查询。
     */
    private void validateAndConnect(String station) {
        Sl651StationService service = context.getStationService();
        if (service == null) {
            if (context.isAuthEnforce()) {
                rejectAuth(station, "站码映射服务不可用", false);
            } else {
                validateLegacyToken(station);
            }
            return;
        }
        try {
            context.getExecutor().execute(() -> {
                Sl651StationInfo info;
                try {
                    info = service.findStation(station);
                } catch (Throwable e) {
                    log.error("[{}] 解析站码 {} 失败", address, station, e);
                    info = null;
                }
                Sl651StationInfo resolved = info;
                ChannelHandlerContext current = ctx;
                if (current != null && current.channel().isActive()) {
                    current.executor().execute(() -> onStationResolved(station, resolved));
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            rejectAuth(station, "认证线程池已满", false);
        }
    }

    private void onStationResolved(String station, Sl651StationInfo info) {
        if (sessionInfo != null) {
            return;
        }
        if (ctx == null || !ctx.channel().isActive()) {
            authPending.set(false);
            return;
        }
        String remoteIp = remoteIp();
        String failureKey = station + "|" + remoteIp;
        Sl651AuthFailureTracker tracker = context.getAuthFailureTracker();
        if (tracker.isLocked(failureKey)) {
            rejectAuth(station, "认证失败次数过多，已临时锁定", false);
            return;
        }
        if (info != null && !info.isEnabled()) {
            rejectAuth(station, "站码已停用", false);
            return;
        }
        if (info != null && info.hasPassword()) {
            if (context.isIpAllowlistEnabled() && !Sl651IpMatcher.matches(info.getIpAllowlist(), remoteIp)) {
                rejectAuth(station, "来源 IP 不在白名单", true);
                return;
            }
            int password = authFrame != null ? authFrame.getPassword() : -1;
            boolean matched = Sl651PasswordHasher.matches(info.getPasswordHmac(), context.getPasswordPepper(), password);
            if (!matched && info.isRotating()) {
                matched = Sl651PasswordHasher.matches(info.getPreviousPasswordHmac(), context.getPasswordPepper(), password);
            }
            if (!matched) {
                context.getMetrics().increment(Sl651Metrics.PASSWORD_FAIL);
                rejectAuth(station, "帧密码校验失败", true);
                return;
            }
            tracker.onSuccess(failureKey);
            echoCapable = info.getEchoCapable();
            legacyAuth = false;
            if (info.getAccessToken() == null || info.getAccessToken().isBlank()) {
                rejectAuth(station, "站码映射缺少设备 ACCESS_TOKEN", false);
                return;
            }
            validateToken(info.getAccessToken(), station);
            return;
        }
        if (context.isLegacyWindowOpen()) {
            echoCapable = 0;
            legacyAuth = true;
            context.getMetrics().increment(Sl651Metrics.LEGACY_AUTH);
            log.warn("[{}] 站{} 使用 legacy 认证（未配置密码或映射缺失）", address, station);
            validateLegacyToken(station);
            return;
        }
        rejectAuth(station, "未配置站码密码且 legacy 窗口已关闭", false);
    }

    private void validateLegacyToken(String station) {
        validateToken(context.getTokenPrefix() + station, station);
    }

    private void validateToken(String token, String station) {
        transportService.process(DeviceTransportType.SL651,
                TransportProtos.ValidateDeviceTokenRequestMsg.newBuilder().setToken(token).build(),
                new TransportServiceCallback<>() {
                    @Override
                    public void onSuccess(ValidateDeviceCredentialsResponse msg) {
                        if (ctx == null || !ctx.channel().isActive()) {
                            authPending.set(false);
                            return;
                        }
                        if (!msg.hasDeviceInfo()) {
                            rejectAuth(station, "凭据校验失败(无匹配设备)", true);
                            return;
                        }
                        if (!context.getSessionRegistry().register(station, ctx, context.isReplaceOnConflict())) {
                            context.getMetrics().increment(Sl651Metrics.SESSION_CONFLICT);
                            rejectAuth(station, "站码已在其他连接上活动", false);
                            return;
                        }
                        openSession(msg, station);
                    }

                    @Override
                    public void onError(Throwable e) {
                        log.error("[{}] 站{}凭据校验异常", address, station, e);
                        rejectAuth(station, "凭据校验异常", true);
                    }
                });
    }

    private void rejectAuth(String station, String reason, boolean countFailure) {
        context.getMetrics().increment(Sl651Metrics.AUTH_FAIL);
        if (countFailure) {
            context.getAuthFailureTracker().onFailure(station + "|" + remoteIp());
        }
        log.info("[{}] 站{}认证拒绝: {}", address, station, reason);
        authPending.set(false);
        pendingFrames.clear();
        authFrame = null;
        context.getSessionRegistry().unregister(station, ctx);
        if (inetAddress != null) {
            context.getRateLimitService().onAuthFailure(inetAddress);
        }
        close();
    }

    private String remoteIp() {
        if (inetAddress != null && inetAddress.getAddress() != null) {
            return inetAddress.getAddress().getHostAddress();
        }
        return address;
    }

    private void openSession(ValidateDeviceCredentialsResponse msg, String station) {
        UUID sessionId = UUID.randomUUID();
        TransportProtos.SessionInfoProto info = SessionInfoCreator.create(msg, context, sessionId);
        applyProfileConfig(msg);
        transportService.process(info, SESSION_EVENT_MSG_OPEN,
                new TransportServiceCallback<>() {
                    @Override
                    public void onSuccess(Void unused) {
                        transportService.registerAsyncSession(info, Sl651SessionHandler.this);
                        sessionInfo = info;
                        stationCode = station;
                        connected.set(true);
                        authPending.set(false);
                        authFrame = null;
                        if (inetAddress != null) {
                            context.getRateLimitService().onAuthSuccess(inetAddress);
                        }
                        context.getMetrics().increment(Sl651Metrics.AUTH_SUCCESS);
                        log.info("[{}][{}] SL651 设备会话已建立, 站码={}, legacy={}", address, sessionId, station, legacyAuth);
                        drainPendingFrames();
                    }

                    @Override
                    public void onError(Throwable e) {
                        log.error("[{}] 打开 SL651 会话失败", address, e);
                        context.getSessionRegistry().unregister(station, ctx);
                        authPending.set(false);
                        pendingFrames.clear();
                        close();
                    }
                });
    }

    private void drainPendingFrames() {
        SL651Frame frame;
        while ((frame = pendingFrames.poll()) != null) {
            processFrame(frame);
        }
    }

    /**
     * 从凭据校验结果中读取 SL651 Device Profile 传输配置；缺失时回退默认。
     */
    private void applyProfileConfig(ValidateDeviceCredentialsResponse msg) {
        if (msg.getDeviceProfile() != null && msg.getDeviceProfile().getProfileData() != null
                && msg.getDeviceProfile().getProfileData().getTransportConfiguration() instanceof Sl651DeviceProfileTransportConfiguration) {
            profileConfig = (Sl651DeviceProfileTransportConfiguration) msg.getDeviceProfile().getProfileData().getTransportConfiguration();
            log.info("[{}] 应用 SL651 设备配置: statusAsAttr={}, 键前缀={}, 上报类型={}, 单飞行={}, 投递等待={}ms, 过期保护={}ms",
                    address, profileConfig.isStatusReportAsAttribute(), profileConfig.getTelemetryKeyPrefix(),
                    profileConfig.getReportTypes(), isSerializeNonEcho(), getRpcTimeoutMs(), getRpcRetryExpireGuardMs());
        } else {
            profileConfig = new Sl651DeviceProfileTransportConfiguration();
        }
    }

    /** 型号级单飞行开关：Profile 覆盖全局；null 表示沿用传输全局配置 */
    private boolean isSerializeNonEcho() {
        Boolean override = profileConfig.getSerializeNonEcho();
        return override != null ? override : context.isSerializeNonEcho();
    }

    /** 型号级投递等待：非正值或 null 沿用全局配置 */
    private long getRpcTimeoutMs() {
        Long override = profileConfig.getRpcTimeoutMs();
        return override != null && override > 0 ? override : context.getRpcTimeoutMs();
    }

    /** 型号级过期保护：负值或 null 沿用全局配置 */
    private long getRpcRetryExpireGuardMs() {
        Long override = profileConfig.getRpcRetryExpireGuardMs();
        return override != null && override >= 0 ? override : context.getRpcRetryExpireGuardMs();
    }

    /**
     * SL651 上报分流：状态/事件报 → 设备属性；遥测报 → 遥测（M3）。
     * 每帧同时把原始二进制帧以 hex 形式留存为设备 client 属性 rawFrame，便于排查/重放。
     */
    private void processFrame(SL651Frame frame) {
        if (context.isRawFrameStoreEnabled()) {
            storeRawFrame(frame);
        }
        // 确认帧在数据上行之前回复：帧已正确接收即应答，与要素是否解析出值无关
        sendAck(frame);
        java.util.List<TransportProtos.KeyValueProto> kvList = buildKvList(frame);
        if (kvList.isEmpty()) {
            return;
        }
        if (profileConfig.isStatusReportAsAttribute() && isStatusReport(frame)) {
            TransportProtos.PostAttributeMsg attrMsg = TransportProtos.PostAttributeMsg.newBuilder()
                    .addAllKv(kvList).build();
            transportService.process(sessionInfo, attrMsg, TransportServiceCallback.EMPTY);
        } else {
            TransportProtos.TsKvListProto tsKvList = TransportProtos.TsKvListProto.newBuilder()
                    .setTs(System.currentTimeMillis())
                    .addAllKv(kvList)
                    .build();
            TransportProtos.PostTelemetryMsg telemetryMsg = TransportProtos.PostTelemetryMsg.newBuilder()
                    .addTsKvList(tsKvList).build();
            transportService.process(sessionInfo, telemetryMsg, TransportServiceCallback.EMPTY);
        }
    }

    /**
     * 将整帧原始字节以 hex 形式作为 client 属性留存（覆盖写，仅保留最新一帧）。
     */
    private void storeRawFrame(SL651Frame frame) {
        byte[] raw = frame.getRawFrame();
        if (raw == null || raw.length == 0) {
            return;
        }
        StringBuilder sb = new StringBuilder(raw.length * 2);
        for (byte b : raw) {
            sb.append(String.format("%02X", b));
        }
        TransportProtos.PostAttributeMsg rawAttr = TransportProtos.PostAttributeMsg.newBuilder()
                .addKv(TransportProtos.KeyValueProto.newBuilder()
                        .setKey("rawFrame")
                        .setType(TransportProtos.KeyValueType.STRING_V)
                        .setStringV(sb.toString())
                        .build())
                .build();
        transportService.process(sessionInfo, rawAttr, TransportServiceCallback.EMPTY);
    }

    /**
     * 回复确认帧（M2/M4 模式终端要求中心站正确接收后应答）。
     *
     * 不应答的情形：ack 关闭、CRC/结构无效、功能码在排除列表（默认链路维持报 0x2F）。
     * 写失败仅记录日志——终端会按规约超时重发，不必重试写入。
     */
    private void sendAck(SL651Frame frame) {
        try {
            if (!context.shouldAck(frame)) {
                return;
            }
            byte[] ack = context.buildAck(frame);
            ChannelHandlerContext ctx = channelCtx;
            if (ack == null || ctx == null || !ctx.channel().isActive()) {
                return;
            }
            ctx.writeAndFlush(Unpooled.wrappedBuffer(ack));
            if (log.isDebugEnabled()) {
                log.debug("[{}] 已回确认帧: 功能码=0x{}, 流水号=0x{}", address,
                        Integer.toHexString(frame.getFunctionCode()).toUpperCase(),
                        Integer.toHexString(frame.getSerialNumber()).toUpperCase());
            }
        } catch (Exception e) {
            log.warn("[{}] 回写确认帧失败: {}", address, e.getMessage());
        }
    }

    /**
     * 构建遥测键值对（纯逻辑见 {@link Sl651KvBuilder}）。
     *
     * 键模式由 transport.sl651.keys.mode 决定：
     *  - dual（默认）：同时下发原始标识符键（FF97）与表映射业务键（w21003）；
     *  - mapped：仅业务键（规则链可不做翻译）；
     *  - raw：仅原始键（最贴近 TB 原生，业务词汇交给规则链按租户自由翻译）。
     */
    private java.util.List<TransportProtos.KeyValueProto> buildKvList(SL651Frame frame) {
        java.util.List<TransportProtos.KeyValueProto> kvList = Sl651KvBuilder.build(
                frame,
                context.getElementMappingProvider(),
                profileConfig.getTelemetryKeyPrefix(),
                context.getKeysMode(),
                profileConfig.getElementMappings());
        if (log.isDebugEnabled()) {
            log.debug("[{}] 遥测键({} 组): {}", address, kvList.size(), kvList);
        }
        return kvList;
    }

    private boolean isStatusReport(SL651Frame frame) {
        // 仅按报文类型（功能码）判定是否为状态/事件报，避免"帧内含一个 0x45 状态要素"就把整帧误判为状态报、
        // 导致正常遥测数据被整体路由到属性。SL651 中人工置数报(0x35)属于典型的非遥测上报。
        return frame.getFunctionCode() == 0x35;
    }

    private void doDisconnect() {
        if (stationCode != null) {
            context.getSessionRegistry().unregister(stationCode, ctx);
        }
        if (sessionInfo == null) {
            authPending.set(false);
            pendingFrames.clear();
            authFrame = null;
            return;
        }
        connected.set(false);
        // 会话关闭：取消所有超时任务，未完成的 RPC 以错误回执结束
        pendingByRequestId.values().forEach(p -> {
            cancelTimeout(p);
            sendErrorRpc(p.requestId, "SL651 会话已关闭");
        });
        pendingByRequestId.clear();
        serialToRequestId.clear();
        refreshPendingGauge();
        try {
            transportService.process(sessionInfo, TransportActivityManager.SESSION_EVENT_MSG_CLOSED, TransportServiceCallback.EMPTY);
        } catch (Throwable e) {
            log.warn("[{}] 关闭会话事件发送异常", address, e);
        }
        try {
            transportService.deregisterSession(sessionInfo);
        } catch (Throwable e) {
            log.warn("[{}] 注销会话异常", address, e);
        }
        log.info("[{}] SL651 会话已关闭", address);
    }

    // ============ M4 下行 RPC ============

    @Override
    public void onToDeviceRpcRequest(UUID sessionId, TransportProtos.ToDeviceRpcRequestMsg rpcRequest) {
        String methodName = rpcRequest.getMethodName();
        Sl651RpcMethod rpcMethod = Sl651RpcMethod.find(methodName).orElse(null);
        if (rpcMethod == null) {
            log.info("[{}] 不支持的 SL651 RPC 方法: {}", address, methodName);
            sendErrorRpc(rpcRequest.getRequestId(), "Unsupported SL651 RPC method: " + methodName);
            return;
        }
        if (lastHeader == null || sessionInfo == null) {
            log.info("[{}] 尚无有效上行帧头，无法下发 RPC 命令: {}", address, methodName);
            sendErrorRpc(rpcRequest.getRequestId(), "No uplink frame received yet");
            return;
        }

        int functionCode = rpcMethod.getFunctionCode();
        byte[] params = rpcRequest.getParams() != null ? rpcRequest.getParams().getBytes(java.nio.charset.StandardCharsets.UTF_8) : null;

        // 控制类命令重放防护：指纹=站码+功能码+载荷哈希；同一 requestId 视为 core 重试，放行
        if (rpcMethod.isReplaySensitive()
                && !context.getReplayGuard().allow(
                        Sl651ReplayGuard.fingerprint(stationCode, functionCode, rpcRequest.getParams()),
                        rpcRequest.getRequestId())) {
            log.warn("[{}] 拦截重复控制命令（重放防护）: method={}, requestId={}",
                    address, methodName, rpcRequest.getRequestId());
            context.getMetrics().increment(Sl651Metrics.REPLAY_BLOCKED);
            sendErrorRpc(rpcRequest.getRequestId(), "Duplicate control command blocked by SL651 replay guard");
            return;
        }

        // 核心重试会沿用同一 requestId：先移除旧 pending（新 attempt 重新分配串号），
        // 旧串号的迟到应答自然变成「未匹配帧」。
        removePendingByRequestId(rpcRequest.getRequestId());

        if (isSerializeNonEcho() && echoCapable != 1 && !pendingByRequestId.isEmpty()) {
            sendErrorRpc(rpcRequest.getRequestId(), "SL651 终端串行忙碌，请稍后重试");
            return;
        }
        int serialNumber = allocateSerialNumber();
        if (serialNumber < 0) {
            log.warn("[{}] SL651 串号已耗尽，拒绝下发 RPC: method={}", address, methodName);
            sendErrorRpc(rpcRequest.getRequestId(), "SL651 serial number exhausted");
            return;
        }
        byte[] command = commandEncoder.build(lastHeader, functionCode, serialNumber, params);
        context.getTraceBuffer().record(stationCode, "DL", functionCode, serialNumber, command, "rpc:" + methodName);
        ctx.channel().writeAndFlush(Unpooled.wrappedBuffer(command));
        log.info("[{}] 下发 SL651 命令: method={}, 功能码=0x{:02X}, 流水号=0x{:04X}", address, methodName, functionCode, serialNumber);

        // 写通道成功：仅持久化 RPC（或调试模式）上报 SENT；非持久化默认跳过，减少状态消息与持久化写入
        if (rpcRequest.getPersisted() || context.isRpcReportSent()) {
            transportService.process(sessionInfo, rpcRequest, RpcStatus.SENT, TransportServiceCallback.EMPTY);
        }

        long now = System.currentTimeMillis();
        long expirationTime = rpcRequest.getExpirationTime() > 0 ? rpcRequest.getExpirationTime() : 0L;
        PendingRpc pending = new PendingRpc(rpcRequest.getRequestId(), serialNumber, rpcMethod, now,
                expirationTime, rpcRequest);
        long remainingLife = expirationTime > 0 ? expirationTime - now : Long.MAX_VALUE;
        // 剩余寿命已不足保护窗口：直接以 EXPIRED 结束，不安排超时，也不再触发重试
        if (remainingLife <= getRpcRetryExpireGuardMs()) {
            log.info("[{}] RPC {} 剩余寿命 {}ms 不足保护窗口，直接上报 EXPIRED", address, rpcRequest.getRequestId(), remainingLife);
            context.getMetrics().recordRpcLatency(0);
            reportExpired(pending);
            return;
        }
        pendingByRequestId.put(pending.requestId, pending);
        serialToRequestId.put(serialNumber, pending.requestId);
        refreshPendingGauge();
        long delay = Math.min(Math.max(getRpcTimeoutMs(), context.getRpcRetryMinIntervalMs()), remainingLife);
        scheduleRpcTimeout(pending, delay);
    }

    /**
     * 轮转分配 16 位串号，跳过在用串号；无可用串号返回 -1（不覆盖已有映射）。
     */
    private int allocateSerialNumber() {
        for (int i = 0; i < 0xFFFF; i++) {
            int serial = serialCounter.incrementAndGet() & 0xFFFF;
            if (serial == 0) {
                continue;
            }
            if (!serialToRequestId.containsKey(serial)) {
                return serial;
            }
        }
        return -1;
    }

    private void scheduleRpcTimeout(PendingRpc pending, long delayMs) {
        Runnable task = () -> onRpcTimeout(pending.requestId);
        ChannelHandlerContext channel = channelCtx != null ? channelCtx : ctx;
        if (channel != null) {
            try {
                pending.timeoutFuture = channel.executor().schedule(task, delayMs, TimeUnit.MILLISECONDS);
                return;
            } catch (RejectedExecutionException e) {
                log.warn("[{}] 调度 RPC 超时任务失败: requestId={}", address, pending.requestId);
            }
        }
        try {
            // 降级：通道未就绪时用 Netty 全局调度器，保证 pending 仍能按时清理
            pending.timeoutFuture = io.netty.util.concurrent.GlobalEventExecutor.INSTANCE
                    .schedule(task, delayMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            log.warn("[{}] 调度 RPC 超时任务失败(降级): requestId={}", address, pending.requestId);
        }
    }

    /**
     * 响应等待到期：原子移除 pending 后按剩余寿命决定上报 TIMEOUT（核心可重试）或 EXPIRED（不重试）。
     * 若 pending 已被应答完成或重试替换，直接返回，保证只上报一次。
     */
    private void onRpcTimeout(int requestId) {
        PendingRpc pending = pendingByRequestId.remove(requestId);
        if (pending == null) {
            return;
        }
        serialToRequestId.remove(pending.serialNumber, requestId);
        refreshPendingGauge();
        context.getMetrics().recordRpcLatency(System.currentTimeMillis() - pending.sentAt);
        long remainingLife = pending.expirationTime > 0
                ? pending.expirationTime - System.currentTimeMillis() : Long.MAX_VALUE;
        if (remainingLife <= getRpcRetryExpireGuardMs()) {
            reportExpired(pending);
            return;
        }
        if (sessionInfo == null) {
            return;
        }
        context.getMetrics().increment(Sl651Metrics.RETRY_COUNT);
        context.getMetrics().onStationAnomaly(stationCode, true);
        transportService.process(sessionInfo, pending.requestMsg, RpcStatus.TIMEOUT, TransportServiceCallback.EMPTY);
        log.info("[{}] RPC {} 响应超时，已上报 TIMEOUT（剩余寿命 {}ms，由核心决定重试）",
                address, requestId, remainingLife);
    }

    private void reportExpired(PendingRpc pending) {
        context.getMetrics().increment(Sl651Metrics.RETRY_SUPPRESSED);
        if (sessionInfo == null) {
            return;
        }
        transportService.process(sessionInfo, pending.requestMsg, RpcStatus.EXPIRED, TransportServiceCallback.EMPTY);
        log.info("[{}] RPC {} 已过期，上报 EXPIRED（不再重试）", address, pending.requestId);
    }

    private void removePendingByRequestId(int requestId) {
        PendingRpc existing = pendingByRequestId.remove(requestId);
        if (existing != null) {
            serialToRequestId.remove(existing.serialNumber, requestId);
            cancelTimeout(existing);
        }
        refreshPendingGauge();
    }

    private boolean removePending(PendingRpc pending) {
        if (!pendingByRequestId.remove(pending.requestId, pending)) {
            return false;
        }
        serialToRequestId.remove(pending.serialNumber, pending.requestId);
        cancelTimeout(pending);
        refreshPendingGauge();
        return true;
    }

    private void refreshPendingGauge() {
        context.getMetrics().setRpcPending(pendingByRequestId.size());
    }

    private void cancelTimeout(PendingRpc pending) {
        ScheduledFuture<?> future = pending.timeoutFuture;
        if (future != null) {
            future.cancel(false);
            pending.timeoutFuture = null;
        }
    }

    /**
     * 把上行帧匹配到待回复的 RPC：
     * 1. 优先按「流水号 + 应答功能码」匹配；
     * 2. 迁移期（legacy）保留功能码兜底，用于尚未回填流水号的终端。
     */
    private String completeRpcIfMatched(SL651Frame frame) {
        if (pendingByRequestId.isEmpty()) {
            return null;
        }
        int fc = frame.getFunctionCode();
        int serial = frame.getSerialNumber();
        Integer requestId = serialToRequestId.get(serial);
        PendingRpc pending = requestId != null ? pendingByRequestId.get(requestId) : null;
        if (pending != null && pending.method.getResponseFunctionCodes().contains(fc)) {
            if (removePending(pending)) {
                replyRpc(pending, frame, "serial");
                return "serial";
            }
            return null;
        }
        if (context.isLegacyMatchFallbackEnabled()) {
            for (PendingRpc candidate : pendingByRequestId.values()) {
                if (candidate.method.getResponseFunctionCodes().contains(fc) && removePending(candidate)) {
                    replyRpc(candidate, frame, "function-code");
                    return "function-code";
                }
            }
            return null;
        }
        if (context.isWindowMatchEnabled() && tryWindowMatch(frame)) {
            return "window";
        }
        return null;
    }

    /**
     * 仅用于「串行单飞行 + 终端不回填流水号」的降级场景：
     * 要求 pending 恰好一条、应答功能码匹配、帧时间可解析且足够新。
     */
    private boolean tryWindowMatch(SL651Frame frame) {
        if (pendingByRequestId.size() != 1) {
            return false;
        }
        PendingRpc candidate = pendingByRequestId.values().iterator().next();
        if (!candidate.method.getResponseFunctionCodes().contains(frame.getFunctionCode())) {
            return false;
        }
        long now = System.currentTimeMillis();
        if (now - candidate.sentAt > context.getRpcWindowMs()) {
            return false;
        }
        long frameTime = parseFrameTime(frame);
        if (frameTime <= 0) {
            context.getMetrics().increment(Sl651Metrics.WINDOW_NO_TIME);
            log.debug("[{}] 窗口匹配拒绝：帧缺少可解析时间, 流水号=0x{:04X}",
                    address, frame.getSerialNumber());
            return false;
        }
        if (Math.abs(now - frameTime) > context.getRpcWindowFreshnessMs()
                || frameTime < candidate.sentAt - context.getRpcWindowMs()) {
            return false;
        }
        if (removePending(candidate)) {
            replyRpc(candidate, frame, "window");
            return true;
        }
        return false;
    }

    private long parseFrameTime(SL651Frame frame) {
        String value = frame.getReportTimeString();
        if (value == null || value.length() < 10 || "未知时间".equals(value)) {
            value = frame.getObservationTimeString();
        }
        if (value == null || value.length() < 10 || "未知时间".equals(value)) {
            return -1;
        }
        String pattern = value.length() >= 12 ? "yyMMddHHmmss" : "yyMMddHHmm";
        try {
            LocalDateTime time = LocalDateTime.parse(value, DateTimeFormatter.ofPattern(pattern));
            return time.toInstant(SL651_ZONE).toEpochMilli();
        } catch (DateTimeParseException e) {
            return -1;
        }
    }

    private void replyRpc(PendingRpc pending, SL651Frame frame, String matchedBy) {
        context.getMetrics().recordRpcLatency(System.currentTimeMillis() - pending.sentAt);
        String payload = buildRpcPayload(frame);
        TransportProtos.ToDeviceRpcResponseMsg response = TransportProtos.ToDeviceRpcResponseMsg.newBuilder()
                .setRequestId(pending.requestId)
                .setPayload(payload)
                .build();
        transportService.process(sessionInfo, response, TransportServiceCallback.EMPTY);
        log.info("[{}] RPC {} 收到终端应答并已回执, 功能码=0x{:02X}, 流水号=0x{:04X}, matchedBy={}",
                address, pending.requestId, frame.getFunctionCode(), frame.getSerialNumber(), matchedBy);
        if (pending.method == Sl651RpcMethod.CHANGE_PASSWORD && "serial".equals(matchedBy)) {
            autoConfirmPasswordRotation();
        }
    }

    private void autoConfirmPasswordRotation() {
        Sl651StationService service = context.getStationService();
        String station = stationCode;
        if (service == null || station == null) {
            return;
        }
        try {
            context.getExecutor().execute(() -> service.confirmPasswordRotation(station));
        } catch (java.util.concurrent.RejectedExecutionException e) {
            log.warn("[{}] 自动确认密码轮换任务被拒绝: station={}", address, station);
        }
    }

    private String buildRpcPayload(SL651Frame frame) {
        ObjectNode root = context.getMapper().createObjectNode();
        root.put("station", frame.getTelemetryStationAddressString());
        root.put("functionCode", frame.getFunctionCode());
        ObjectNode values = root.putObject("values");
        for (DataElement element : frame.getDataElements()) {
            double v = element.getValue();
            if (!Double.isNaN(v)) {
                values.put(element.getElementName(), v);
            }
        }
        try {
            return context.getMapper().writeValueAsString(root);
        } catch (Exception e) {
            return "{\"functionCode\":" + frame.getFunctionCode() + "}";
        }
    }

    private void sendErrorRpc(int requestId, String errorMsg) {
        if (sessionInfo == null) {
            return;
        }
        TransportProtos.ToDeviceRpcResponseMsg response = TransportProtos.ToDeviceRpcResponseMsg.newBuilder()
                .setRequestId(requestId)
                .setError(errorMsg)
                .build();
        transportService.process(sessionInfo, response, TransportServiceCallback.EMPTY);
    }

    private static class PendingRpc {
        final int requestId;
        final int serialNumber;
        final Sl651RpcMethod method;
        final long sentAt;
        /** 核心下发的过期时间（epoch ms），<=0 表示无过期时间 */
        final long expirationTime;
        final TransportProtos.ToDeviceRpcRequestMsg requestMsg;
        volatile ScheduledFuture<?> timeoutFuture;

        PendingRpc(int requestId, int serialNumber, Sl651RpcMethod method, long sentAt,
                   long expirationTime, TransportProtos.ToDeviceRpcRequestMsg requestMsg) {
            this.requestId = requestId;
            this.serialNumber = serialNumber;
            this.method = method;
            this.sentAt = sentAt;
            this.expirationTime = expirationTime;
            this.requestMsg = requestMsg;
        }
    }

    private void close() {
        // 主动关闭当前通道
        if (ctx != null && ctx.channel().isActive()) {
            ctx.close();
        }
    }

    private ChannelHandlerContext ctx;

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        this.ctx = ctx;
        if (ctx.channel().remoteAddress() instanceof InetSocketAddress) {
            inetAddress = (InetSocketAddress) ctx.channel().remoteAddress();
            if (!context.getRateLimitService().checkAddress(inetAddress)) {
                log.info("[{}] IP 连接限流触发, 关闭连接", address);
                ctx.close();
                return;
            }
        }
        log.info("[{}] SL651 终端连接建立", ctx.channel().remoteAddress());
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
        if (evt instanceof IdleStateEvent && IdleState.READER_IDLE == ((IdleStateEvent) evt).state()) {
            log.info("[{}] 读空闲超时, 关闭连接", address);
            doDisconnect();
            ctx.close();
            return;
        }
        super.userEventTriggered(ctx, evt);
    }

    // ============ SessionMsgListener（下行，M4 实现 RPC） ============

    public TransportProtos.SessionInfoProto getSessionInfo() {
        return sessionInfo;
    }

    @Override
    public void onGetAttributesResponse(TransportProtos.GetAttributeResponseMsg getAttributesResponse) {
        log.trace("[{}] SL651 属性读取响应暂未实现", address);
    }

    @Override
    public void onAttributeUpdate(UUID sessionId, TransportProtos.AttributeUpdateNotificationMsg attributeUpdateNotification) {
        log.trace("[{}] SL651 属性下发暂未实现", address);
    }

    @Override
    public void onRemoteSessionCloseCommand(UUID sessionId, TransportProtos.SessionCloseNotificationProto sessionCloseNotification) {
        log.trace("[{}] 收到远端会话关闭命令", address);
        close();
    }

    @Override
    public void onToServerRpcResponse(TransportProtos.ToServerRpcResponseMsg toServerResponse) {
        log.trace("[{}] 服务端 RPC 响应暂未实现", address);
    }

    @Override
    public void onDeviceDeleted(org.thingsboard.server.common.data.id.DeviceId deviceId) {
        log.info("[{}] 设备被删除: {}", address, deviceId);
        close();
    }
}