package com.yunji.simulator.jt808;

import com.yunji.hygiene.constant.JT808Const;
import com.yunji.hygiene.entity.domain.DataPacket;
import com.yunji.hygiene.resp.jt808.CommonResp;
import com.yunji.hygiene.resp.jt808.RegisterResp;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.util.AttributeKey;

import java.util.concurrent.TimeUnit;

public class SimulatorHandler extends SimpleChannelInboundHandler<DataPacket> {

    public static final AttributeKey<DeviceSession> ATTR_SESSION =
            AttributeKey.valueOf("SIM_SESSION");

    /** 心跳周期：按你时序图的“周期性”，你可改成 50s/60s */
    private final int heartbeatSeconds;

    public SimulatorHandler(int heartbeatSeconds) {
        this.heartbeatSeconds = heartbeatSeconds;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        DeviceSession session = ctx.channel().attr(ATTR_SESSION).get();
        if (session == null) {
            // 理论不会发生：main 中绑定了
            ctx.close();
            return;
        }

        // 连接建立 -> 先发注册 0x0100
        ctx.writeAndFlush(new TerminalRegisterReq(session));
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, DataPacket msg) {
        short msgId = msg.getHeader().getMsgId();
        DeviceSession session = ctx.channel().attr(ATTR_SESSION).get();

        // 1) 注册应答 0x8100：取鉴权码 -> 发鉴权 0x0102
        if (msgId == JT808Const.SERVER_RESP_REGISTER && msg instanceof RegisterResp) {
            RegisterResp r = (RegisterResp) msg;

            String authCode = r.getAuthCode(); // 关键：靠 ClientJT808Decoder 才能拿到
            session.setAuthCode(authCode);

            // 发鉴权 0x0102
            ctx.writeAndFlush(new TerminalAuthReq(session, authCode));
            return;
        }

        // 2) 通用应答 0x8001：判断是不是对鉴权的 ACK
        if (msgId == JT808Const.SERVER_RESP_COMMON && msg instanceof CommonResp) {
            CommonResp cr = (CommonResp) msg;

            short replyId = cr.getReplyId();
            byte result = cr.getResult();

            // 如果平台对 “终端鉴权(0x0102)” 进行了通用应答，replyId 会是 0x0102
            if (replyId == JT808Const.TERMINAL_MSG_AUTH && result == CommonResp.SUCCESS) {
                if (!session.isAuthed()) {
                    session.setAuthed(true);
                    startHeartbeat(ctx, session);
                }
            }
            return;
        }

        // 3) 平台下发指令 0x8900（你后面要做的话）
        if (msgId == JT808Const.TERMINAL_MSG_TRANS) {
            // 这里按你们 0x8900 的格式解析，然后回 0x0001 终端通用应答
            // 由于你们 Encoder 对 0x8900 有特殊处理（会把 msg.payload 追加进去）
            // 建议你后续把 0x8900 单独做一个 TerminalTransAckReq 来匹配你们业务
            // 这里只给出通用应答示例（replyFlowId/replyMsgId 你需要从下发包里取）
        }
    }

    private void startHeartbeat(ChannelHandlerContext ctx, DeviceSession session) {
        // 用同一个 EventLoop 线程调度，不要 new Timer
        ctx.executor().scheduleAtFixedRate(() -> {
            if (ctx.channel().isActive()) {
                ctx.writeAndFlush(new TerminalHeartbeatReq(session));
            }
        }, heartbeatSeconds, heartbeatSeconds, TimeUnit.SECONDS);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        // 这里不要疯狂打印堆栈（1000连接会爆），只打印摘要
        System.out.println("[SIM-ERR] " + ctx.channel().remoteAddress() + " " + cause.getMessage());
        ctx.close();
    }
}
