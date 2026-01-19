package com.yunji.simulator.jt8082.handler;

import com.yunji.simulator.jt8082.DeviceSession;
import com.yunji.simulator.jt8082.JT808Const;
import com.yunji.simulator.jt8082.codec.Jt808Packets;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.AttributeKey;

/**
 * 设备行为逻辑
 */
public class SimulatorClientHandler extends SimpleChannelInboundHandler<Object> {

    public static final AttributeKey<DeviceSession> ATTR_SESSION =
            AttributeKey.valueOf("SIM_SESSION");

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        DeviceSession s = ctx.channel().attr(ATTR_SESSION).get();
        // 连接上：立即发注册 0x0100
        sendRegister(ctx, s);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Object msg) {
        DeviceSession s = ctx.channel().attr(ATTR_SESSION).get();

        if (msg instanceof Jt808Packets.RegisterResp) {
            Jt808Packets.RegisterResp r = (Jt808Packets.RegisterResp) msg;

            // 释放 body（retainedSlice）
            if (r.body != null) r.body.release();

            if (r.result == 0) {
                s.setAuthCode(r.authCode);
                s.setState(DeviceSession.State.REGISTERED);

                // 收到 0x8100：发鉴权 0x0102
                sendAuth(ctx, s);
            } else {
                // 注册失败：可选择 close 或重试
                ctx.close();
            }
            return;
        }

        if (msg instanceof Jt808Packets.ServerCommonResp) {
            Jt808Packets.ServerCommonResp r = (Jt808Packets.ServerCommonResp) msg;

            // 释放 body（retainedSlice）
            if (r.body != null) r.body.release();

            // 如果是对鉴权 0x0102 的应答成功，可以标记 AUTHED（取决于你服务端逻辑）
            // 这里简单：看到 result==0 就当 ok
            if (r.result == 0) {
                s.setState(DeviceSession.State.AUTHED);
            }
            return;
        }

        // 其他下行：如果是 0x8900（你们自定义下发），终端需要回 0x0001
        if (msg instanceof Jt808Packets.InboundPacket) {
            Jt808Packets.InboundPacket p = (Jt808Packets.InboundPacket) msg;

            // 释放 body（retainedSlice）
            if (p.body != null) p.body.release();

            if (p.msgId == JT808Const.TERMINAL_MSG_TRANS) {
                // 回终端通用应答 0x0001：replyFlowId=对方flowId，replyId=对方msgId
                Jt808Packets.TerminalCommonRespPacket ack =
                        new Jt808Packets.TerminalCommonRespPacket(
                                s.getImei(),
                                s.nextFlowId(),
                                p.flowId,
                                p.msgId,
                                (byte) 0 // success
                        );
                ctx.writeAndFlush(ack);
            }
        }
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
        if (!(evt instanceof IdleStateEvent)) return;

        IdleStateEvent e = (IdleStateEvent) evt;
        if (e.state() == IdleState.WRITER_IDLE) {
            DeviceSession s = ctx.channel().attr(ATTR_SESSION).get();
            // 定时心跳（无论是否鉴权成功都可以发，取决于你们协议）
            Jt808Packets.HeartbeatPacket hb =
                    new Jt808Packets.HeartbeatPacket(s.getImei(), s.nextFlowId());
            ctx.writeAndFlush(hb);
        }
    }

    private void sendRegister(ChannelHandlerContext ctx, DeviceSession s) {
        // 这里注册体字段由 Main 把配置塞进 Session 或者直接写死也行
        // 为了让 handler 更通用：由 Main 在 session 里保存注册信息更好
        // 这里我简单用固定内容（你可改成从 ctx.channel().attr 拿 config）
        String terminalId = s.getImei().substring(8, 15);
        String plateNo = "TEST" + terminalId;

        Jt808Packets.RegisterPacket reg =
                new Jt808Packets.RegisterPacket(
                        s.getImei(),
                        s.nextFlowId(),
                        (short) 44,
                        (short) 3,
                        "YUNJI",
                        "HYGIENE1",
                        terminalId,
                        (byte) 0,
                        plateNo
                );

        ctx.writeAndFlush(reg);
    }

    private void sendAuth(ChannelHandlerContext ctx, DeviceSession s) {
        String authCode = s.getAuthCode();
        if (authCode == null) authCode = "SUCCESS";

        Jt808Packets.AuthPacket auth =
                new Jt808Packets.AuthPacket(s.getImei(), s.nextFlowId(), authCode);

        ctx.writeAndFlush(auth);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        ctx.close();
    }
}
