package io.geekidea.boot.jt8082;

import io.netty.buffer.ByteBuf;

/**
 * JT808协议工具类
 * 主要提供JT808协议的XOR校验功能
 */
public class JT808Util {

    /**
     * 计算JT808协议数据包的校验码
     * 对header+body部分做逐字节异或运算，得到校验码
     *
     * @param bb 包含header+body部分的ByteBuf
     * @return 计算得到的校验码字节
     */
    public static byte xorSum(ByteBuf bb) {
        // 保存当前readerIndex位置，避免影响后续读取
        int idx = bb.readerIndex();
        // 获取可读字节数
        int len = bb.readableBytes();
        // 初始化校验码为0x00
        byte cs = 0x00;
        
        // 逐字节进行异或运算
        for (int i = 0; i < len; i++) {
            // 获取当前字节并与校验码进行异或运算
            cs ^= bb.getByte(idx + i);
        }
        
        return cs;
    }
}
