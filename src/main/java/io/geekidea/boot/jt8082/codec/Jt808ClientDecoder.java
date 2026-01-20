package io.geekidea.boot.jt8082.codec;

import io.geekidea.boot.jt8082.ImeiUtil;
import io.geekidea.boot.jt8082.JT808Const;
import io.geekidea.boot.jt8082.JT808Util;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;

import java.util.List;

/**
 * 客户端解码器：Frame(不含0x7e) -> InboundPacket / RegisterResp / ServerCommonResp
 * 将服务器发送的JT808协议帧解码为具体的消息对象
 *
 * 说明：
 * - 前置必须用 DelimiterBasedFrameDecoder 以 0x7e 切帧
 * - 这里收到的是“帧体”(转义后的 header+body+cs)，需要进行反转义和解校验
 */
public class Jt808ClientDecoder extends ByteToMessageDecoder {

    /**
     * 解码方法，将接收到的ByteBuf转换为具体的消息对象
     *
     * @param ctx  通道处理上下文
     * @param in   输入的ByteBuf（已由DelimiterBasedFrameDecoder切帧，不含0x7e）
     * @param out  输出列表，用于存放解码后的对象
     */
    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        // 检查输入ByteBuf是否可读
        if (!in.isReadable()) return;

        // 读取本帧的原始字节数组
        byte[] raw = new byte[in.readableBytes()];
        in.readBytes(raw);

        // 反转义处理：将转义后的字节数组转换为原始的header+body+cs
        ByteBuf bb = Jt808Escape.unescape(raw);

        // 检查数据包长度是否合法：至少包含12字节的header和1字节的checksum
        if (bb.readableBytes() < 12 + 1) {
            // 释放ByteBuf资源
            bb.release();
            return;
        }

        // 校验数据包完整性
        // 获取数据包尾部的校验码
        byte pkgCs = bb.getByte(bb.writerIndex() - 1);
        // 将writerIndex移动到校验码前，排除校验码进行校验计算
        bb.writerIndex(bb.writerIndex() - 1);
        // 计算校验码（异或校验）
        byte cal = JT808Util.xorSum(bb);
        
        // 校验码不匹配，丢弃数据包
        if (pkgCs != cal) {
            bb.release();
            return;
        }

        // 解包header部分
        Jt808Packets.InboundPacket p = new Jt808Packets.InboundPacket();
        // 读取消息ID
        p.msgId = bb.readShort();
        // 读取消息体属性
        p.msgBodyProps = bb.readShort();

        // 读取6字节的IMEI（压缩格式）
        byte[] imei6 = new byte[6];
        bb.readBytes(imei6);
        // 将压缩格式的IMEI转换为完整的IMEI字符串
        p.imei = ImeiUtil.byteToImei(imei6);

        // 读取流水号
        p.flowId = bb.readShort();

        // 解包body部分
        // 获取包体长度
        int bodyLen = p.bodyLen();
        // 检查包体长度是否合法
        if (bodyLen < 0 || bodyLen > bb.readableBytes()) {
            bb.release();
            return;
        }
        // 读取包体内容，使用retainedSlice()增加引用计数，交给上层对象持有
        p.body = bb.readRetainedSlice(bodyLen);

        // 根据消息ID转换为更具体的消息对象
        if (p.msgId == JT808Const.SERVER_RESP_REGISTER) {
            // 注册响应消息
            out.add(Jt808Packets.RegisterResp.parse(p));
        } else if (p.msgId == JT808Const.SERVER_RESP_COMMON) {
            // 通用响应消息
            out.add(Jt808Packets.ServerCommonResp.parse(p));
        } else {
            // 其他消息类型，直接添加原始数据包
            out.add(p);
        }

        // 释放ByteBuf资源，body已通过retainedSlice()交给上层对象持有
        bb.release();
    }
}
