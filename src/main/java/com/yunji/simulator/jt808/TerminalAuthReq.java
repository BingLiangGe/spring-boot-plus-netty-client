package com.yunji.simulator.jt808;

import com.yunji.hygiene.constant.JT808Const;
import com.yunji.hygiene.entity.domain.DataPacket;
import io.netty.buffer.ByteBuf;

public class TerminalAuthReq extends DataPacket {

    private final String authCode;

    public TerminalAuthReq(DeviceSession session, String authCode) {
        this.authCode = authCode == null ? "" : authCode;

        this.getHeader().setMsgId(JT808Const.TERMINAL_MSG_AUTH);
        this.getHeader().setImei(session.getImei());
        this.getHeader().setFlowId(session.nextFlowId());
    }

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        byte[] bytes = authCode.getBytes(JT808Const.DEFAULT_CHARSET);
        bb.writeBytes(bytes);
        return bb;
    }
}
