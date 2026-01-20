package io.geekidea.boot.jt8082.codec;

import io.geekidea.boot.jt8082.JT808Const;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;

/**
 * JT808协议转义工具类
 * 实现JT808协议的转义和反转义功能，用于处理数据帧中的特殊字符
 */
public class Jt808Escape {

    /**
     * 转义处理：将原始数据转换为符合JT808协议格式的数据
     * 转义规则：0x7e -> 0x7d 0x02；0x7d -> 0x7d 0x01
     * 并在数据前后添加数据包分隔符0x7e
     *
     * @param raw 原始数据ByteBuf
     * @return 转义后的ByteBuf，包含0x7e包裹
     */
    public static ByteBuf escape(ByteBuf raw) {
        // 获取原始数据的可读字节数
        int len = raw.readableBytes();
        // 创建一个直接缓冲区，大小为原始数据长度 + 16（预留转义和分隔符空间）
        ByteBuf out = ByteBufAllocator.DEFAULT.directBuffer(len + 16);

        // 写入数据包起始分隔符0x7e
        out.writeByte(JT808Const.PKG_DELIMITER);
        
        // 遍历原始数据，处理转义
        for (int i = 0; i < len; i++) {
            // 获取当前字节（使用getByte，不改变readerIndex）
            byte b = raw.getByte(raw.readerIndex() + i);
            
            // 0x7e转义为0x7d 0x02
            if (b == 0x7e) {
                out.writeByte(0x7d);
                out.writeByte(0x02);
            } 
            // 0x7d转义为0x7d 0x01
            else if (b == 0x7d) {
                out.writeByte(0x7d);
                out.writeByte(0x01);
            } 
            // 其他字节直接写入
            else {
                out.writeByte(b);
            }
        }
        
        // 写入数据包结束分隔符0x7e
        out.writeByte(JT808Const.PKG_DELIMITER);
        
        return out;
    }

    /**
     * 反转义处理：将符合JT808协议格式的数据转换为原始数据
     * 反转义规则：0x7d 0x01 -> 0x7d；0x7d 0x02 -> 0x7e
     *
     * @param raw 转义后的字节数组
     * @return 反转义后的ByteBuf
     */
    public static ByteBuf unescape(byte[] raw) {
        // 获取原始数据长度
        int len = raw.length;
        // 创建一个堆缓冲区，大小为原始数据长度
        ByteBuf out = ByteBufAllocator.DEFAULT.heapBuffer(len);

        // 遍历原始数据，处理反转义
        for (int i = 0; i < len; i++) {
            byte b = raw[i];
            
            // 处理0x7d转义序列
            if (b == 0x7d) {
                // 检查是否还有下一个字节，避免数组越界
                if (i + 1 >= len) {
                    // 异常情况：最后一个字节是0x7d，直接跳出循环
                    break;
                }
                
                // 获取下一个字节
                byte next = raw[i + 1];
                
                // 0x7d 0x01反转义为0x7d
                if (next == 0x01) {
                    out.writeByte(0x7d);
                    i++; // 跳过下一个字节
                } 
                // 0x7d 0x02反转义为0x7e
                else if (next == 0x02) {
                    out.writeByte(0x7e);
                    i++; // 跳过下一个字节
                } 
                // 其他情况，直接写入0x7d
                else {
                    out.writeByte(b);
                }
            } 
            // 其他字节直接写入
            else {
                out.writeByte(b);
            }
        }
        
        return out;
    }
}
