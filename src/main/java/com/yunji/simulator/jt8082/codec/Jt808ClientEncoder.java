package com.yunji.simulator.jt8082.codec;

import com.yunji.simulator.jt8082.ImeiUtil;
import com.yunji.simulator.jt8082.JT808Util;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;

/**
 * 客户端编码器：OutboundPacket -> ByteBuf（含 0x7e 包裹）
 */
public class Jt808ClientEncoder extends MessageToByteEncoder<Jt808Packets.OutboundPacket> {

    @Override
    protected void encode(ChannelHandlerContext ctx, Jt808Packets.OutboundPacket msg, ByteBuf out) {
        // 先写 raw（不含 0x7e，不含转义）
        ByteBuf raw = ByteBufAllocator.DEFAULT.heapBuffer(128);

        // 预留：msgId(2)+msgProps(2)
        raw.writeShort(msg.msgId());
        int msgPropsIndex = raw.writerIndex();
        raw.writeShort(0); // placeholder

        // imei(6)
        raw.writeBytes(ImeiUtil.imeiToByte(msg.imei()));

        // flowId(2)
        raw.writeShort(msg.flowId() & 0xFFFF);

        // body
        int bodyStart = raw.writerIndex();
        msg.writeBody(raw);
        int bodyLen = raw.writerIndex() - bodyStart;

        // msgProps：低10位为 bodyLen，其他位这里保持 0
        short msgProps = (short) (bodyLen & 0x03FF);
        raw.setShort(msgPropsIndex, msgProps);

        // checksum（对 header+body xor）
        byte cs = JT808Util.xorSum(raw);
        raw.writeByte(cs);

        // 转义 + 包裹 0x7e
        ByteBuf escaped = Jt808Escape.escape(raw);
        out.writeBytes(escaped);

        raw.release();
        escaped.release();
    }
}
