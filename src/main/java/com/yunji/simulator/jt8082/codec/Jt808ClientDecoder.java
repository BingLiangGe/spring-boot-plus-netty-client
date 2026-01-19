package com.yunji.simulator.jt8082.codec;

import com.yunji.simulator.jt8082.ImeiUtil;
import com.yunji.simulator.jt8082.JT808Const;
import com.yunji.simulator.jt8082.JT808Util;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;

import java.util.List;

/**
 * 客户端解码器：Frame(不含0x7e) -> InboundPacket / RegisterResp / ServerCommonResp
 *
 * 说明：
 * - 前置必须用 DelimiterBasedFrameDecoder 以 0x7e 切帧
 * - 这里收到的是“帧体”(转义后的 header+body+cs)，需要 unescape + 校验
 */
public class Jt808ClientDecoder extends ByteToMessageDecoder {

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        if (!in.isReadable()) return;

        // 拿到本帧 raw bytes（注意：in 是 DelimiterBasedFrameDecoder 切出来的，不含 0x7e）
        byte[] raw = new byte[in.readableBytes()];
        in.readBytes(raw);

        // 反转义：得到 header+body+cs
        ByteBuf bb = Jt808Escape.unescape(raw);

        if (bb.readableBytes() < 12 + 1) { // header(12) + cs(1)
            bb.release();
            return;
        }

        // 校验：最后 1 byte 是 checksum
        byte pkgCs = bb.getByte(bb.writerIndex() - 1);
        bb.writerIndex(bb.writerIndex() - 1); // 排除 cs
        byte cal = JT808Util.xorSum(bb);
        if (pkgCs != cal) {
            // 校验失败：丢弃
            bb.release();
            return;
        }

        // 解包：header
        Jt808Packets.InboundPacket p = new Jt808Packets.InboundPacket();
        p.msgId = bb.readShort();
        p.msgBodyProps = bb.readShort();

        byte[] imei6 = new byte[6];
        bb.readBytes(imei6);
        p.imei = ImeiUtil.byteToImei(imei6);

        p.flowId = bb.readShort();

        // body
        int bodyLen = p.bodyLen();
        if (bodyLen < 0 || bodyLen > bb.readableBytes()) {
            bb.release();
            return;
        }
        p.body = bb.readRetainedSlice(bodyLen);

        // 根据 msgId 转成更具体的对象
        if (p.msgId == JT808Const.SERVER_RESP_REGISTER) {
            out.add(Jt808Packets.RegisterResp.parse(p));
        } else if (p.msgId == JT808Const.SERVER_RESP_COMMON) {
            out.add(Jt808Packets.ServerCommonResp.parse(p));
        } else {
            out.add(p);
        }

        // bb 自己释放；body 用 retainedSlice 交给上层对象持有
        bb.release();
    }
}
