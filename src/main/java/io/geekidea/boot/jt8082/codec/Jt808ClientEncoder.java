package io.geekidea.boot.jt8082.codec;

import io.geekidea.boot.jt8082.ImeiUtil;
import io.geekidea.boot.jt8082.JT808Util;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;

/**
 * 客户端编码器：OutboundPacket -> ByteBuf（含 0x7e 包裹）
 * 将OutboundPacket对象编码为JT808协议字节流，并添加0x7e包裹
 */
public class Jt808ClientEncoder extends MessageToByteEncoder<Jt808Packets.OutboundPacket> {

    /**
     * 编码方法，将OutboundPacket对象转换为JT808协议字节流
     *
     * @param ctx  通道处理上下文
     * @param msg  要编码的OutboundPacket对象
     * @param out  输出ByteBuf，用于存放编码后的字节流
     */
    @Override
    protected void encode(ChannelHandlerContext ctx, Jt808Packets.OutboundPacket msg, ByteBuf out) {
        // 创建一个堆缓冲区，用于存放原始数据（不含0x7e和转义）
        ByteBuf raw = ByteBufAllocator.DEFAULT.heapBuffer(128);

        // 写入消息ID（2字节）
        raw.writeShort(msg.msgId());
        
        // 记录消息体属性的索引位置，先写入占位符0
        int msgPropsIndex = raw.writerIndex();
        raw.writeShort(0); // 占位符，后续会更新

        // 写入6字节的IMEI（压缩格式）
        raw.writeBytes(ImeiUtil.imeiToByte(msg.imei()));

        // 写入流水号（2字节），与0xFFFF进行按位与运算确保为正数
        raw.writeShort(msg.flowId() & 0xFFFF);

        // 写入消息体
        int bodyStart = raw.writerIndex(); // 记录消息体起始位置
        msg.writeBody(raw); // 调用消息对象的writeBody方法写入消息体
        int bodyLen = raw.writerIndex() - bodyStart; // 计算消息体长度

        // 更新消息体属性：低10位为消息体长度，其他位保持0
        short msgProps = (short) (bodyLen & 0x03FF);
        raw.setShort(msgPropsIndex, msgProps);

        // 计算并写入校验码：对header+body进行异或校验
        byte cs = JT808Util.xorSum(raw);
        raw.writeByte(cs);

        // 转义处理并添加0x7e包裹
        ByteBuf escaped = Jt808Escape.escape(raw);
        // 将转义后的字节流写入输出ByteBuf
        out.writeBytes(escaped);

        // 释放资源
        raw.release();
        escaped.release();
    }
}
