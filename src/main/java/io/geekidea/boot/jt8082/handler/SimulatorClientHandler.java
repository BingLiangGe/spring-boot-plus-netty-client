package io.geekidea.boot.jt8082.handler;

import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.protocol.Jt808RawBuilder;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.AttributeKey;
import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.atomic.AtomicLong;

@Slf4j
public class SimulatorClientHandler extends ChannelInboundHandlerAdapter {

    public static final AttributeKey<DeviceSession> ATTR_SESSION =
            AttributeKey.valueOf("SIMULATOR_SESSION");

    private final DeviceDbSyncService dbSyncService;
    private final SimulatorProperties props;

    private final AtomicLong hbCounter = new AtomicLong(0);

    public SimulatorClientHandler(DeviceDbSyncService dbSyncService, SimulatorProperties props) {
        this.dbSyncService = dbSyncService;
        this.props = props;
    }

    private DeviceSession session(ChannelHandlerContext ctx) {
        return ctx.channel().attr(ATTR_SESSION).get();
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        DeviceSession s = session(ctx);
        String imei = s == null ? null : s.getImei();

        log.info("[CHANNEL_ACTIVE] imei={} ch={} local={} remote={}",
                imei, ctx.channel().id().asShortText(),
                ctx.channel().localAddress(), ctx.channel().remoteAddress());

        // 你原本的：上线写库（保持不变）
        if (s != null) {
            dbSyncService.markOnline(s, ctx.channel());
        }

        // ✅ 连接后立刻发一次鉴权（可关）
        if (props.isAuthOnConnect() && imei != null && !imei.isEmpty()) {
            String authCode = props.isAuthCodeFromImei() ? imei : "DEFAULT_AUTH";
            ByteBuf auth = Jt808RawBuilder.buildAuth0102(ctx.alloc(), imei, authCode);
            ctx.writeAndFlush(auth);
            log.info("[AUTH_SEND] imei={} authCodeLen={}", imei, authCode.length());
        }

        // ✅ 连接后立刻发一次心跳（避免刚好卡在服务端 60s idle）
        if (props.isHeartbeatEnabled() && imei != null && !imei.isEmpty()) {
            ByteBuf hb = Jt808RawBuilder.buildHeartbeat0002(ctx.alloc(), imei);
            ctx.writeAndFlush(hb);
            log.info("[HB_IMMEDIATE] imei={} sent", imei);
        }
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        DeviceSession s = session(ctx);
        String imei = s == null ? null : s.getImei();

        log.warn("[CHANNEL_INACTIVE] imei={} ch={} local={} remote={}",
                imei, ctx.channel().id().asShortText(),
                ctx.channel().localAddress(), ctx.channel().remoteAddress());

        if (s != null) {
            dbSyncService.markOffline(s, ctx.channel(), "channelInactive");
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        DeviceSession s = session(ctx);
        String imei = s == null ? null : s.getImei();

        log.error("[CHANNEL_EXCEPTION] imei={} ch={} err={}",
                imei, ctx.channel().id().asShortText(),
                cause == null ? "null" : (cause.getClass().getName() + ":" + cause.getMessage()), cause);

        if (s != null) {
            dbSyncService.markOffline(s, ctx.channel(), "exceptionCaught");
        }
        ctx.close();
    }

    /**
     * ✅ 核心：IdleStateHandler 触发 WRITER_IDLE 时，发送 JT808 心跳 0x0002
     */
    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {

        if (evt instanceof IdleStateEvent) {
            IdleStateEvent e = (IdleStateEvent) evt;

            if (e.state() == IdleState.WRITER_IDLE) {
                if (!props.isHeartbeatEnabled()) return;

                DeviceSession s = session(ctx);
                if (s == null || s.getImei() == null || s.getImei().isEmpty()) return;

                if (!ctx.channel().isActive()) return;

                ByteBuf hb = Jt808RawBuilder.buildHeartbeat0002(ctx.alloc(), s.getImei());
                ctx.writeAndFlush(hb);

                long c = hbCounter.incrementAndGet();
                int every = Math.max(1, props.getLogHeartbeatEvery());
                if (c % every == 0) {
                    log.info("[HEARTBEAT] imei={} count={} writerIdleSec={}",
                            s.getImei(), c, props.getHeartbeatWriterIdleSec());
                }
            }
        }

        super.userEventTriggered(ctx, evt);
    }
}
