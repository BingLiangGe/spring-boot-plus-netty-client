package com.yunji.simulator.jt8082.codec;

import com.yunji.simulator.jt8082.JT808Const;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;

public class Jt808Escape {

    /**
     * 转义：0x7e -> 0x7d 0x02；0x7d -> 0x7d 0x01
     */
    public static ByteBuf escape(ByteBuf raw) {
        int len = raw.readableBytes();
        ByteBuf out = ByteBufAllocator.DEFAULT.directBuffer(len + 16);

        out.writeByte(JT808Const.PKG_DELIMITER);
        for (int i = 0; i < len; i++) {
            byte b = raw.getByte(raw.readerIndex() + i);
            if (b == 0x7e) {
                out.writeByte(0x7d);
                out.writeByte(0x02);
            } else if (b == 0x7d) {
                out.writeByte(0x7d);
                out.writeByte(0x01);
            } else {
                out.writeByte(b);
            }
        }
        out.writeByte(JT808Const.PKG_DELIMITER);
        return out;
    }

    /**
     * 反转义：0x7d 0x01 -> 0x7d；0x7d 0x02 -> 0x7e
     */
    public static ByteBuf unescape(byte[] raw) {
        int len = raw.length;
        ByteBuf out = ByteBufAllocator.DEFAULT.heapBuffer(len);

        for (int i = 0; i < len; i++) {
            byte b = raw[i];
            if (b == 0x7d) {
                if (i + 1 >= len) {
                    // 异常：最后一个字节是 0x7d
                    break;
                }
                byte next = raw[i + 1];
                if (next == 0x01) {
                    out.writeByte(0x7d);
                    i++;
                } else if (next == 0x02) {
                    out.writeByte(0x7e);
                    i++;
                } else {
                    out.writeByte(b);
                }
            } else {
                out.writeByte(b);
            }
        }
        return out;
    }
}
