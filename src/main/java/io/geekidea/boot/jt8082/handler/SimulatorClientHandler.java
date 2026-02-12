package io.geekidea.boot.jt8082.handler;

import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.config.*;

import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.util.AttributeKey;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE) // ✅ 每个连接一个 handler，避免定时任务互串
@RequiredArgsConstructor
public class SimulatorClientHandler extends SimpleChannelInboundHandler<ByteBuf> {





    public static final AttributeKey<DeviceSession> ATTR_SESSION =
            AttributeKey.valueOf("SIM_SESSION");

    private final SimulatorProperties props;

    private final DeviceDbSyncService dbSyncService;

    public SimulatorClientHandler(DeviceDbSyncService dbSyncService, SimulatorProperties props) {
        this.dbSyncService = dbSyncService;
        this.props = props;
    }

    private final FlowIdGenerator flowIdGen = new FlowIdGenerator();
    private final AtomicInteger eventIdGen = new AtomicInteger(360000);

    private volatile ScheduledFuture<?> heartbeatFuture;
    private volatile ScheduledFuture<?> tissueFuture;
    private volatile ScheduledFuture<?> versionFuture;

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        DeviceSession session = ctx.channel().attr(ATTR_SESSION).get();
        if (session == null || session.getImei() == null) {
            log.error("[SIM] channelActive but session/imei is null, close. ch={}", ctx.channel().id().asShortText());
            ctx.close();
            return;
        }

        log.info("[SIM] connected imei={} ch={} remote={}",
                session.getImei(), ctx.channel().id().asShortText(), ctx.channel().remoteAddress());

        // 1) 先发鉴权 0x0102
        sendAuth(ctx.channel(), session);

        // 2) 再发注册 0x0100（你服务端有 RegisterMsgHandler）
        sendRegister(ctx.channel(), session);

        // 3) 启动定时：心跳/状态/版本
        startHeartbeat(ctx.channel(), session);
        startTissueReport(ctx.channel(), session);
        startVersionReport(ctx.channel(), session);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, ByteBuf msg) {
        // msg 是“去掉校验”的 payload：msgId(2)+props(2)+imei(6)+flowId(2)+body...
        if (msg.readableBytes() < 12) return;

        int msgId = msg.getUnsignedShort(0);

        // ✅ 收到平台透传下发 0x8900（比如你关服前广播唤醒）
        if (msgId == (JT808MsgId.PLATFORM_TRANSPARENT & 0xFFFF)) {
            DeviceSession session = ctx.channel().attr(ATTR_SESSION).get();
            if (session == null) return;

            log.info("[SIM] recv 0x8900 wakeup imei={} ch={}", session.getImei(), ctx.channel().id().asShortText());

            // 对齐你日志：设备马上回心跳 0x0002 -> 服务端回 0x8001
            sendHeartbeat(ctx.channel(), session);

            if (props.isTriggerReportAfterWakeup()) {
                // 小延迟，模拟“设备醒来后”再上报
                ctx.executor().schedule(() -> sendOneTissue(ctx.channel(), session), 300, TimeUnit.MILLISECONDS);
                ctx.executor().schedule(() -> sendOneVersion(ctx.channel(), session), 800, TimeUnit.MILLISECONDS);
            }
        }

        // 其它消息（0x8001 / 0x8100 等）可以不处理
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        DeviceSession session = ctx.channel().attr(ATTR_SESSION).get();
        log.warn("[SIM] disconnected imei={} ch={}",
                session == null ? "null" : session.getImei(),
                ctx.channel().id().asShortText());

        cancelTimers();
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        DeviceSession session = ctx.channel().attr(ATTR_SESSION).get();
        log.error("[SIM] exception imei={} ch={} err={}",
                session == null ? "null" : session.getImei(),
                ctx.channel().id().asShortText(),
                cause.getMessage(), cause);
        cancelTimers();
        ctx.close();
    }

    // -------------------------
    // 发送：Auth / Register / Heartbeat
    // -------------------------
    private void sendAuth(Channel ch, DeviceSession session) {
        AuthMsg m = new AuthMsg();
        m.getHeader().setImei(session.getImei());
        m.getHeader().setFlowId(flowIdGen.next());
        m.getHeader().setMsgId(JT808MsgId.TERMINAL_AUTH);

        ch.writeAndFlush(m);
    }

    private void sendRegister(Channel ch, DeviceSession session) {
        RegisterMsg m = new RegisterMsg();
        m.getHeader().setImei(session.getImei());
        m.getHeader().setFlowId(flowIdGen.next());
        m.getHeader().setMsgId(JT808MsgId.TERMINAL_REGISTER);

        ch.writeAndFlush(m);
    }

    private void sendHeartbeat(Channel ch, DeviceSession session) {
        HeartbeatMsg hb = new HeartbeatMsg();
        hb.getHeader().setImei(session.getImei());
        hb.getHeader().setFlowId(flowIdGen.next());
        hb.getHeader().setMsgId(JT808MsgId.TERMINAL_HEARTBEAT);

        ch.writeAndFlush(hb);
    }

    // -------------------------
    // 定时：心跳
    // -------------------------
    private void startHeartbeat(Channel ch, DeviceSession session) {
        if (!props.isEnableHeartbeat()) return;
        int sec = Math.max(5, props.getHeartbeatIntervalSec());

        heartbeatFuture = ch.eventLoop().scheduleAtFixedRate(
                () -> {
                    if (ch.isActive()) {
                        sendHeartbeat(ch, session);
                    }
                },
                sec, sec, TimeUnit.SECONDS
        );
    }

    // -------------------------
    // 定时：状态上报（messageType=7，0x0900）
    // -------------------------
    private void startTissueReport(Channel ch, DeviceSession session) {
        if (!props.isEnableTissueReport()) return;

        int intervalSec = Math.max(2, props.getTissueReportIntervalSec());
        int jitterMs = Math.max(0, props.getTissueReportJitterMs());

        // 初始抖动
        int initDelayMs = jitterMs > 0 ? ThreadLocalRandom.current().nextInt(jitterMs) : 0;

        tissueFuture = ch.eventLoop().scheduleAtFixedRate(
                () -> {
                    if (!ch.isActive()) return;
                    sendOneTissue(ch, session);
                },
                initDelayMs, intervalSec * 1000L, TimeUnit.MILLISECONDS
        );
    }

    private void sendOneTissue(Channel ch, DeviceSession session) {
        TissueInfoReportMsg msg = new TissueInfoReportMsg();
        msg.getHeader().setImei(session.getImei());
        msg.getHeader().setFlowId(flowIdGen.next());
        msg.getHeader().setMsgId(JT808MsgId.TERMINAL_REPORT_0900);

        // 生成内容：尽量贴你日志
        msg.setEventId(eventIdGen.incrementAndGet());
        msg.setSleepMode((byte) 0);
        msg.setOutLimitStatus((byte) 0);
        msg.setInLimitStatus((byte) 1);
        msg.setDistanceMsb((byte) 0);
        msg.setDistanceLsb((byte) 0);
        msg.setBattleLevel((byte) ThreadLocalRandom.current().nextInt(20, 100));
        msg.setLockStatus((byte) 1);
        msg.setTissueStatus((byte) 1);
        msg.setRssi((byte) ThreadLocalRandom.current().nextInt(3, 6)); // 3~5

        ch.writeAndFlush(msg);
    }

    // -------------------------
    // 定时：版本上报（messageType=4，0x0900）
    // -------------------------
    private void startVersionReport(Channel ch, DeviceSession session) {
        if (!props.isEnableVersionReport()) return;

        int delaySec = Math.max(0, props.getVersionReportDelaySec());
        int intervalSec = props.getVersionReportIntervalSec(); // 0=只发一次

        // 先延迟发一次
        versionFuture = ch.eventLoop().schedule(() -> {
            if (!ch.isActive()) return;
            sendOneVersion(ch, session);

            // 如果要循环上报：再启动固定频率
            if (intervalSec > 0 && ch.isActive()) {
                versionFuture = ch.eventLoop().scheduleAtFixedRate(
                        () -> {
                            if (ch.isActive()) sendOneVersion(ch, session);
                        },
                        intervalSec, intervalSec, TimeUnit.SECONDS
                );
            }
        }, delaySec, TimeUnit.SECONDS);
    }

    private void sendOneVersion(Channel ch, DeviceSession session) {
        VersionInfoReportMsg msg = new VersionInfoReportMsg();
        msg.getHeader().setImei(session.getImei());
        msg.getHeader().setFlowId(flowIdGen.next());
        msg.getHeader().setMsgId(JT808MsgId.TERMINAL_REPORT_0900);

        msg.setVersion(props.getVersionString());
        ch.writeAndFlush(msg);
    }

    private void cancelTimers() {
        if (heartbeatFuture != null) heartbeatFuture.cancel(false);
        if (tissueFuture != null) tissueFuture.cancel(false);
        if (versionFuture != null) versionFuture.cancel(false);
        heartbeatFuture = null;
        tissueFuture = null;
        versionFuture = null;
    }
}


