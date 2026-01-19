package com.yunji.simulator.jt8082.codec;

import com.yunji.simulator.jt8082.JT808Const;
import com.yunji.simulator.jt8082.ImeiUtil;
import io.netty.buffer.ByteBuf;

import java.nio.charset.Charset;

/**
 * 协议包定义
 */
public class Jt808Packets {

    /**
     * 终端上行：统一接口
     */
    public interface OutboundPacket {
        short msgId();
        String imei();
        short flowId();
        void writeBody(ByteBuf out);
    }

    /**
     * 服务端下行：解码后对象
     */
    public static class InboundPacket {
        public short msgId;
        public short msgBodyProps;
        public String imei;
        public short flowId;
        public ByteBuf body;

        public int bodyLen() {
            return msgBodyProps & 0x03FF;
        }
    }

    /**
     * 0x8100 注册应答
     * body: replyFlowId(2) + result(1) + authCode(N,GBK)
     */
    public static class RegisterResp extends InboundPacket {
        public short replyFlowId;
        public byte result;
        public String authCode;

        public static RegisterResp parse(InboundPacket p) {
            RegisterResp r = new RegisterResp();
            r.msgId = p.msgId;
            r.msgBodyProps = p.msgBodyProps;
            r.imei = p.imei;
            r.flowId = p.flowId;
            r.body = p.body;

            ByteBuf bb = p.body;
            r.replyFlowId = bb.readShort();
            r.result = bb.readByte();
            int left = bb.readableBytes();
            if (left > 0) {
                byte[] bytes = new byte[left];
                bb.readBytes(bytes);
                r.authCode = new String(bytes, JT808Const.DEFAULT_CHARSET);
            } else {
                r.authCode = "";
            }
            return r;
        }
    }

    /**
     * 0x8001 通用应答（服务端->终端）
     * body: replyFlowId(2) + replyId(2) + result(1)
     */
    public static class ServerCommonResp extends InboundPacket {
        public short replyFlowId;
        public short replyId;
        public byte result;

        public static ServerCommonResp parse(InboundPacket p) {
            ServerCommonResp r = new ServerCommonResp();
            r.msgId = p.msgId;
            r.msgBodyProps = p.msgBodyProps;
            r.imei = p.imei;
            r.flowId = p.flowId;
            r.body = p.body;

            ByteBuf bb = p.body;
            r.replyFlowId = bb.readShort();
            r.replyId = bb.readShort();
            r.result = bb.readByte();
            return r;
        }
    }

    /**
     * 构造：0x0100 注册
     */
    public static class RegisterPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;
        private final short provinceId;
        private final short cityId;
        private final String manufacturer;  // 5字节
        private final String terminalType;  // 8字节
        private final String terminalId;    // 7字节
        private final byte plateColor;
        private final String plateNo;       // 变长 GBK

        public RegisterPacket(String imei, short flowId,
                              short provinceId, short cityId,
                              String manufacturer, String terminalType,
                              String terminalId, byte plateColor, String plateNo) {
            this.imei = imei;
            this.flowId = flowId;
            this.provinceId = provinceId;
            this.cityId = cityId;
            this.manufacturer = manufacturer;
            this.terminalType = terminalType;
            this.terminalId = terminalId;
            this.plateColor = plateColor;
            this.plateNo = plateNo;
        }

        @Override public short msgId() { return JT808Const.TERMINAL_MSG_REGISTER; }
        @Override public String imei() { return imei; }
        @Override public short flowId() { return flowId; }

        @Override
        public void writeBody(ByteBuf out) {
            Charset cs = JT808Const.DEFAULT_CHARSET;

            out.writeShort(provinceId);
            out.writeShort(cityId);

            writeFixed(out, manufacturer, 5, cs);
            writeFixed(out, terminalType, 8, cs);
            writeFixed(out, terminalId, 7, cs);

            out.writeByte(plateColor);
            if (plateNo != null && !plateNo.isEmpty()) {
                out.writeBytes(plateNo.getBytes(cs));
            }
        }
    }

    /**
     * 构造：0x0102 鉴权（body=鉴权码 GBK）
     */
    public static class AuthPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;
        private final String authCode;

        public AuthPacket(String imei, short flowId, String authCode) {
            this.imei = imei;
            this.flowId = flowId;
            this.authCode = authCode;
        }

        @Override public short msgId() { return JT808Const.TERMINAL_MSG_AUTH; }
        @Override public String imei() { return imei; }
        @Override public short flowId() { return flowId; }

        @Override
        public void writeBody(ByteBuf out) {
            if (authCode == null) return;
            out.writeBytes(authCode.getBytes(JT808Const.DEFAULT_CHARSET));
        }
    }

    /**
     * 构造：0x0002 心跳（空 body）
     */
    public static class HeartbeatPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;

        public HeartbeatPacket(String imei, short flowId) {
            this.imei = imei;
            this.flowId = flowId;
        }

        @Override public short msgId() { return JT808Const.TERMINAL_MSG_HEARTBEAT; }
        @Override public String imei() { return imei; }
        @Override public short flowId() { return flowId; }

        @Override
        public void writeBody(ByteBuf out) {
            // empty
        }
    }

    /**
     * 构造：0x0001 终端通用应答
     * body: replyFlowId(2)+replyId(2)+result(1)
     */
    public static class TerminalCommonRespPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;
        private final short replyFlowId;
        private final short replyId;
        private final byte result;

        public TerminalCommonRespPacket(String imei, short flowId, short replyFlowId, short replyId, byte result) {
            this.imei = imei;
            this.flowId = flowId;
            this.replyFlowId = replyFlowId;
            this.replyId = replyId;
            this.result = result;
        }

        @Override public short msgId() { return JT808Const.TERMINAL_RESP_COMMON; }
        @Override public String imei() { return imei; }
        @Override public short flowId() { return flowId; }

        @Override
        public void writeBody(ByteBuf out) {
            out.writeShort(replyFlowId);
            out.writeShort(replyId);
            out.writeByte(result);
        }
    }

    /**
     * 固定长度字段：不足补 0x00，超长截断
     */
    private static void writeFixed(ByteBuf buf, String s, int len, Charset cs) {
        byte[] src = s == null ? new byte[0] : s.getBytes(cs);
        if (src.length >= len) {
            buf.writeBytes(src, 0, len);
            return;
        }
        buf.writeBytes(src);
        for (int i = src.length; i < len; i++) {
            buf.writeByte(0x00);
        }
    }
}
