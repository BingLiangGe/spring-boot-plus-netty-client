package com.yunji.simulator.jt808;

import com.yunji.hygiene.constant.JT808Const;
import com.yunji.hygiene.entity.domain.DataPacket;
import io.netty.buffer.ByteBuf;

/**
 * 终端通用应答（0x0001）
 * body: 应答流水号(2) + 应答ID(2) + 结果(1)
 */
public class TerminalCommonRespReq extends DataPacket {

    private final short replyFlowId;
    private final short replyMsgId;
    private final byte result;

    public TerminalCommonRespReq(DeviceSession session, short replyFlowId, short replyMsgId, byte result) {
        this.replyFlowId = replyFlowId;
        this.replyMsgId = replyMsgId;
        this.result = result;

        this.getHeader().setMsgId(JT808Const.TERMINAL_RESP_COMMON);
        this.getHeader().setImei(session.getImei());
        this.getHeader().setFlowId(session.nextFlowId());
    }

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        bb.writeShort(replyFlowId & 0xFFFF);
        bb.writeShort(replyMsgId & 0xFFFF);
        bb.writeByte(result & 0xFF);
        return bb;
    }
}
