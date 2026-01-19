package com.yunji.simulator.jt8082;

import io.netty.buffer.ByteBuf;

/**
 * JT808 工具：XOR 校验
 */
public class JT808Util {

    /**
     * JT808：对 header+body 做逐字节 XOR，得到校验码
     */
    public static byte xorSum(ByteBuf bb) {
        int idx = bb.readerIndex();
        int len = bb.readableBytes();
        byte cs = 0x00;
        for (int i = 0; i < len; i++) {
            cs ^= bb.getByte(idx + i);
        }
        return cs;
    }
}
