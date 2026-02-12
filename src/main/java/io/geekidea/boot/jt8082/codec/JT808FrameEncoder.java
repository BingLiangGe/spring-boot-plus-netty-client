package io.geekidea.boot.jt8082.codec;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import io.netty.buffer.ByteBufUtil;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import io.netty.util.ReferenceCountUtil;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class JT808FrameEncoder extends MessageToByteEncoder<DataPacket> {

    private static final byte FLAG = 0x7e;
    private static final byte ESC  = 0x7d;
    private static final byte ESC_01 = 0x01;
    private static final byte ESC_02 = 0x02;

    @Override
    protected void encode(ChannelHandlerContext ctx, DataPacket msg, ByteBuf out) {
        ByteBuf raw = null;
        ByteBuf escaped = null;
        try {
            raw = msg.toByteBufMsg();

            // bodyLen = total - 12（你服务端就是这么算）
            short bodyLen = (short) (raw.readableBytes() - 12);
            short bodyProps = createMsgBodyProps(bodyLen);

            // 覆盖写回 msgId + bodyProps 到前4字节
            raw.setShort(0, msg.getHeader().getMsgId());
            raw.setShort(2, bodyProps);

            // 计算 XOR 校验并追加
            byte check = calcXor(raw);
            raw.writeByte(check);

            // ✅ 打印 raw（含校验，不含 7e）
            if (log.isDebugEnabled()) {
                log.debug("encode raw :{},hex:{}", ctx.channel().remoteAddress(), ByteBufUtil.hexDump(raw));
            }

            // 转义
            escaped = escape(raw);

            // 输出 7e + escaped + 7e
            out.writeByte(FLAG);
            out.writeBytes(escaped);
            out.writeByte(FLAG);

        } finally {
            ReferenceCountUtil.safeRelease(raw);
            ReferenceCountUtil.safeRelease(escaped);
        }
    }

    private short createMsgBodyProps(short bodyLen) {
        // 你服务端的 getMsgBodyLength() = msgBodyProps & 0x3ff
        // 所以这里只填低10位就够了
        return (short) (bodyLen & 0x03FF);
    }

    private byte calcXor(ByteBuf buf) {
        byte cs = 0;
        for (int i = buf.readerIndex(); i < buf.writerIndex(); i++) {
            cs ^= buf.getByte(i);
        }
        return cs;
    }

    private ByteBuf escape(ByteBuf raw) {
        ByteBuf out = ByteBufAllocator.DEFAULT.heapBuffer(raw.readableBytes() * 2);
        for (int i = raw.readerIndex(); i < raw.writerIndex(); i++) {
            byte b = raw.getByte(i);
            if (b == FLAG) {
                out.writeByte(ESC).writeByte(ESC_02);
            } else if (b == ESC) {
                out.writeByte(ESC).writeByte(ESC_01);
            } else {
                out.writeByte(b);
            }
        }
        return out;
    }
}
