package com.yunji.simulator.jt808;

import com.yunji.hygiene.constant.JT808Const;
import com.yunji.hygiene.entity.domain.DataPacket;
import io.netty.buffer.ByteBuf;

/** 终端心跳（0x0002），空 body */
public class TerminalHeartbeatReq extends DataPacket {

    public TerminalHeartbeatReq(DeviceSession session) {
        this.getHeader().setMsgId(JT808Const.TERMINAL_MSG_HEARTBEAT);
        this.getHeader().setImei(session.getImei());
        this.getHeader().setFlowId(session.nextFlowId());
    }

    @Override
    public ByteBuf toByteBufMsg() {
        return super.toByteBufMsg(); // 无 body
    }
}
