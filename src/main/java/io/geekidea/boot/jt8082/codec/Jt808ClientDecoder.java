package io.geekidea.boot.jt8082.codec;

import io.geekidea.boot.jt8082.ImeiUtil;
import io.geekidea.boot.jt8082.JT808Const;
import io.geekidea.boot.jt8082.JT808Util;
import io.netty.buffer.ByteBuf;
import io.netty.handler.codec.ByteToMessageDecoder;
import io.netty.channel.ChannelHandlerContext;

import java.util.List;

public class Jt808ClientDecoder extends ByteToMessageDecoder {

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        if (!in.isReadable()) return;

        // 读出当前帧（已切帧，不含 0x7e）
        byte[] raw = new byte[in.readableBytes()];
        in.readBytes(raw);

        ByteBuf bb = null;
        try {
            bb = Jt808Escape.unescape(raw);

            if (bb.readableBytes() < 12 + 1) {
                return;
            }

            byte pkgCs = bb.getByte(bb.writerIndex() - 1);
            bb.writerIndex(bb.writerIndex() - 1);
            byte cal = JT808Util.xorSum(bb);
            if (pkgCs != cal) {
                return;
            }

            // header
            Jt808Packets.InboundPacket p = new Jt808Packets.InboundPacket();
            p.msgId = bb.readShort();
            p.msgBodyProps = bb.readShort();

            byte[] imei6 = new byte[6];
            bb.readBytes(imei6);
            p.imei = ImeiUtil.byteToImei(imei6);

            p.flowId = bb.readShort();

            int bodyLen = p.bodyLen();
            if (bodyLen < 0 || bodyLen > bb.readableBytes()) {
                return;
            }

            // ✅ 不再 retainedSlice，把 body 直接读成 byte[]
            byte[] body = new byte[bodyLen];
            bb.readBytes(body);
            p.bodyBytes = body;

            // ✅ parse 出 POJO（不持有 ByteBuf，自然不会泄漏）
            if (p.msgId == JT808Const.SERVER_RESP_REGISTER) {
                out.add(Jt808Packets.RegisterResp.parse(p));
            } else if (p.msgId == JT808Const.SERVER_RESP_COMMON) {
                out.add(Jt808Packets.ServerCommonResp.parse(p));
            } else {
                out.add(p);
            }
        } finally {
            // ✅ 无论成功/失败/异常，bb 都一定释放
            if (bb != null) {
                bb.release();
            }
        }
    }
}
