package com.yunji.simulator.jt808;

import com.yunji.hygiene.codec.JT808Decoder;
import com.yunji.hygiene.constant.JT808Const;
import com.yunji.hygiene.entity.domain.DataPacket;
import com.yunji.hygiene.resp.jt808.CommonResp;
import com.yunji.hygiene.resp.jt808.RegisterResp;
import io.netty.buffer.ByteBuf;

/**
 * 客户端专用 Decoder：
 * - 复用服务端 JT808Decoder 的转义还原与校验逻辑
 * - 扩展 parse：让 0x8100/0x8001 能解析成具体对象，避免 payload 被释放后读不到 body
 */
public class ClientJT808Decoder extends JT808Decoder {

    @Override
    public DataPacket parse(ByteBuf bb) {
        int i = bb.readerIndex();
        short msgId = bb.getShort(i);

        DataPacket packet;
        switch (msgId) {
            case JT808Const.SERVER_RESP_REGISTER: // 0x8100
                packet = new RegisterResp();
                // RegisterResp 没有 ByteBuf 构造器，所以我们用 DataPacket(ByteBuf) 方式？
                // ✅ 这里更稳：直接 new RegisterRespProxy(bb)，见下方补充
                packet = new RegisterRespProxy(bb);
                break;
            case JT808Const.SERVER_RESP_COMMON:    // 0x8001
                packet = new CommonRespProxy(bb);
                break;
            default:
                // 其他不关心的，仍然用 DataPacket
                packet = new DataPacket(bb);
                break;
        }

        packet.parse();
        return packet;
    }

    /**
     * 让 RegisterResp 能按你工程的“解析模式”（ByteBuf 构造 + parseBody）工作
     */
    public static class RegisterRespProxy extends RegisterResp {
        public RegisterRespProxy(ByteBuf byteBuf) {
            super();
            // 复用 DataPacket(payload) 构造方式
            this.payload = byteBuf;
        }

        @Override
        public void parseBody() {
            // 对齐 RegisterResp.toByteBufMsg() 的 body 格式：
            // replyFlowId(2) + result(1) + authCode(变长, GBK)
            ByteBuf bb = this.payload;
            this.setReplyFlowId(bb.readShort());
            this.setResult(bb.readByte());
            if (bb.readableBytes() > 0) {
                byte[] rest = new byte[bb.readableBytes()];
                bb.readBytes(rest);
                this.setAuthCode(new String(rest, JT808Const.DEFAULT_CHARSET));
            } else {
                this.setAuthCode("");
            }
        }
    }

    public static class CommonRespProxy extends CommonResp {
        public CommonRespProxy(ByteBuf byteBuf) {
            super();
            this.payload = byteBuf;
        }

        @Override
        public void parseBody() {
            // 通用应答 body：replyFlowId(2) + replyId(2) + result(1)
            ByteBuf bb = this.payload;
            this.setReplyFlowId(bb.readShort());
            this.setReplyId(bb.readShort());
            this.setResult(bb.readByte());
        }
    }
}
