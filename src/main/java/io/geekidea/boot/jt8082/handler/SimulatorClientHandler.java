package io.geekidea.boot.jt8082.handler;

import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.AttributeKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.SocketAddress;

/**
 * 模拟器客户端 Handler：
 * - channelActive：标记在线（t_container.online_status=1）
 * - channelInactive/exception：标记离线（t_container.online_status=0）
 * - writer idle：可在此发送 JT808 心跳（可选）
 */
public class SimulatorClientHandler extends ChannelInboundHandlerAdapter {

    private static final Logger log = LoggerFactory.getLogger(SimulatorClientHandler.class);

    public static final AttributeKey<DeviceSession> ATTR_SESSION =
            AttributeKey.valueOf("SIMULATOR_SESSION");

    private final DeviceDbSyncService dbSyncService;

    public SimulatorClientHandler(DeviceDbSyncService dbSyncService) {
        this.dbSyncService = dbSyncService;
    }

    private static DeviceSession session(ChannelHandlerContext ctx) {
        return ctx.channel().attr(ATTR_SESSION).get();
    }

    private static String imei(ChannelHandlerContext ctx) {
        DeviceSession s = session(ctx);
        return s == null ? "null" : s.getImei();
    }

    private static String chId(ChannelHandlerContext ctx) {
        return ctx.channel().id().asShortText();
    }

    private static SocketAddress local(ChannelHandlerContext ctx) {
        return ctx.channel().localAddress();
    }

    private static SocketAddress remote(ChannelHandlerContext ctx) {
        return ctx.channel().remoteAddress();
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        log.info("[CHANNEL_ACTIVE] imei={} ch={} local={} remote={}",
                imei(ctx), chId(ctx), local(ctx), remote(ctx));
        // 标记在线
        DeviceSession s = session(ctx);
        if (s != null) {
            dbSyncService.markOnline(s, ctx.channel());
        }
    }



    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        log.warn("[CHANNEL_INACTIVE] imei={} ch={} local={} remote={}",
                imei(ctx), chId(ctx), local(ctx), remote(ctx));

        // 标记离线
        DeviceSession s = session(ctx);
        if (s != null) {
            dbSyncService.markOffline(s, ctx.channel(), "channelInactive");
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        log.error("[CHANNEL_EXCEPTION] imei={} ch={} local={} remote={} err={}",
                imei(ctx), chId(ctx), local(ctx), remote(ctx),
                cause == null ? "null" : (cause.getClass().getName() + ": " + cause.getMessage()),
                cause);

        // 异常也标记离线
        DeviceSession s = session(ctx);
        if (s != null) {
            dbSyncService.markOffline(s, ctx.channel(), "exceptionCaught");
        }

        ctx.close();
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
        if (evt instanceof IdleStateEvent) {
            IdleStateEvent e = (IdleStateEvent) evt;
            if (e.state() == IdleState.WRITER_IDLE) {
                log.info("[WRITER_IDLE] imei={} ch={} -> heartbeat if needed",
                        imei(ctx), chId(ctx));

                // TODO：在这里 ctx.writeAndFlush(心跳消息)
            }
        }
        super.userEventTriggered(ctx, evt);
    }
}
