package io.geekidea.boot.jt8082.codec;

import io.geekidea.boot.jt8082.JT808Const;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

import java.nio.charset.Charset;

/**
 * JT808协议包定义类
 * 包含JT808协议的各种数据包结构和解析方法
 */
public class Jt808Packets {

    /**
     * 终端上行数据包接口
     * 定义了终端向服务器发送数据包的统一接口
     */
    public interface OutboundPacket {
        /**
         * 获取消息ID
         * @return 消息ID
         */
        short msgId();
        
        /**
         * 获取设备IMEI号
         * @return 设备IMEI号
         */
        String imei();

        /**
         * 获取流水号
         * @return 流水号
         */
        short flowId();
        
        /**
         * 写入消息体到ByteBuf
         * @param out 目标ByteBuf
         */
        void writeBody(ByteBuf out);
    }

    public static class InboundPacket {
        /** 消息ID */
        public short msgId;
        /** 消息体属性 */
        public short msgBodyProps;
        /** 设备IMEI号 */
        public String imei;
        /** 流水号 */
        public short flowId;

        // ✅ 只保留 byte[]，不再依赖 ByteBuf
        public byte[] bodyBytes;

        /**
         * 获取消息体长度（低10位）
         */
        public int bodyLen() {
            return msgBodyProps & 0x03FF;
        }
    }

    public static class RegisterResp extends InboundPacket {
        public short replyFlowId;
        public byte result;
        public String authCode;

        public static RegisterResp parse(InboundPacket p) {
            RegisterResp r = new RegisterResp();

            // 复制基础字段
            r.msgId = p.msgId;
            r.msgBodyProps = p.msgBodyProps;
            r.imei = p.imei;
            r.flowId = p.flowId;
            r.bodyBytes = p.bodyBytes;

            // ✅ 从 bodyBytes 解析（最少需要 2 + 1 = 3 字节）
            byte[] bytes = (p.bodyBytes == null) ? new byte[0] : p.bodyBytes;
            ByteBuf bb = Unpooled.wrappedBuffer(bytes);
            try {
                if (bb.readableBytes() < 3) {
                    // 数据不足，按“空/异常包”兜底，不抛异常
                    r.replyFlowId = 0;
                    r.result = (byte) 0xFF;
                    r.authCode = "";
                    return r;
                }

                r.replyFlowId = bb.readShort();
                r.result = bb.readByte();

                int left = bb.readableBytes();
                if (left > 0) {
                    byte[] auth = new byte[left];
                    bb.readBytes(auth);
                    r.authCode = new String(auth, JT808Const.DEFAULT_CHARSET);
                } else {
                    r.authCode = "";
                }
                return r;
            } finally {
                // wrappedBuffer 也是 ByteBuf，习惯性释放
                bb.release();
            }
        }
    }

    public static class ServerCommonResp extends InboundPacket {
        public short replyFlowId;
        public short replyId;
        public byte result;

        public static ServerCommonResp parse(InboundPacket p) {
            ServerCommonResp r = new ServerCommonResp();

            // 复制基础字段
            r.msgId = p.msgId;
            r.msgBodyProps = p.msgBodyProps;
            r.imei = p.imei;
            r.flowId = p.flowId;
            r.bodyBytes = p.bodyBytes;

            // ✅ 0x8001 消息体最少 2 + 2 + 1 = 5 字节
            byte[] bytes = (p.bodyBytes == null) ? new byte[0] : p.bodyBytes;
            ByteBuf bb = Unpooled.wrappedBuffer(bytes);
            try {
                if (bb.readableBytes() < 5) {
                    // 数据不足，兜底，不抛异常
                    r.replyFlowId = 0;
                    r.replyId = 0;
                    r.result = (byte) 0xFF;
                    return r;
                }

                r.replyFlowId = bb.readShort();
                r.replyId = bb.readShort();
                r.result = bb.readByte();
                return r;
            } finally {
                bb.release();
            }
        }
    }


    /**
     * 0x0100 注册请求数据包
     * 终端向服务器发送的注册请求
     */
    public static class RegisterPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;
        private final short provinceId;
        private final short cityId;
        private final String manufacturer;  // 5字节 制造商ID
        private final String terminalType;  // 8字节 终端型号
        private final String terminalId;    // 7字节 终端ID
        private final byte plateColor;      // 车牌颜色
        private final String plateNo;       // 变长 GBK 车牌号

        /**
         * 构造函数
         * @param imei 设备IMEI号
         * @param flowId 流水号
         * @param provinceId 省份ID
         * @param cityId 城市ID
         * @param manufacturer 制造商ID
         * @param terminalType 终端型号
         * @param terminalId 终端ID
         * @param plateColor 车牌颜色
         * @param plateNo 车牌号
         */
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

        /**
         * 写入消息体到ByteBuf
         * @param out 目标ByteBuf
         */
        @Override
        public void writeBody(ByteBuf out) {
            Charset cs = JT808Const.DEFAULT_CHARSET;

            // 写入省份ID和城市ID
            out.writeShort(provinceId);
            out.writeShort(cityId);

            // 写入固定长度字段：制造商ID(5字节)、终端型号(8字节)、终端ID(7字节)
            writeFixed(out, manufacturer, 5, cs);
            writeFixed(out, terminalType, 8, cs);
            writeFixed(out, terminalId, 7, cs);

            // 写入车牌颜色和车牌号
            out.writeByte(plateColor);
            if (plateNo != null && !plateNo.isEmpty()) {
                out.writeBytes(plateNo.getBytes(cs));
            }
        }
    }

    /**
     * 0x0102 鉴权请求数据包
     * 终端向服务器发送的鉴权请求
     * 消息体格式：authCode(N,GBK) 鉴权码
     */
    public static class AuthPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;
        private final String authCode;

        /**
         * 构造函数
         * @param imei 设备IMEI号
         * @param flowId 流水号
         * @param authCode 鉴权码
         */
        public AuthPacket(String imei, short flowId, String authCode) {
            this.imei = imei;
            this.flowId = flowId;
            this.authCode = authCode;
        }

        @Override public short msgId() { return JT808Const.TERMINAL_MSG_AUTH; }
        @Override public String imei() { return imei; }
        @Override public short flowId() { return flowId; }

        /**
         * 写入消息体到ByteBuf
         * @param out 目标ByteBuf
         */
        @Override
        public void writeBody(ByteBuf out) {
            if (authCode == null) return;
            out.writeBytes(authCode.getBytes(JT808Const.DEFAULT_CHARSET));
        }
    }

    /**
     * 0x0002 心跳数据包
     * 终端向服务器发送的心跳请求，消息体为空
     */
    public static class HeartbeatPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;

        /**
         * 构造函数
         * @param imei 设备IMEI号
         * @param flowId 流水号
         */
        public HeartbeatPacket(String imei, short flowId) {
            this.imei = imei;
            this.flowId = flowId;
        }

        @Override public short msgId() { return JT808Const.TERMINAL_MSG_HEARTBEAT; }
        @Override public String imei() { return imei; }
        @Override public short flowId() { return flowId; }

        /**
         * 写入消息体到ByteBuf
         * 心跳消息体为空
         * @param out 目标ByteBuf
         */
        @Override
        public void writeBody(ByteBuf out) {
            // 空消息体
        }
    }

    /**
     * 0x0001 终端通用应答数据包
     * 终端对服务器请求的通用应答
     * 消息体格式：replyFlowId(2)+replyId(2)+result(1)
     */
    public static class TerminalCommonRespPacket implements OutboundPacket {
        private final String imei;
        private final short flowId;
        private final short replyFlowId;  // 应答流水号
        private final short replyId;      // 应答消息ID
        private final byte result;        // 结果：0-成功，1-失败，2-消息有误，3-不支持

        /**
         * 构造函数
         * @param imei 设备IMEI号
         * @param flowId 流水号
         * @param replyFlowId 应答流水号
         * @param replyId 应答消息ID
         * @param result 结果
         */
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

        /**
         * 写入消息体到ByteBuf
         * @param out 目标ByteBuf
         */
        @Override
        public void writeBody(ByteBuf out) {
            out.writeShort(replyFlowId);
            out.writeShort(replyId);
            out.writeByte(result);
        }
    }

    /**
     * 写入固定长度字符串到ByteBuf
     * 不足补0x00，超长截断
     * @param buf 目标ByteBuf
     * @param s 要写入的字符串
     * @param len 固定长度
     * @param cs 字符集
     */
    private static void writeFixed(ByteBuf buf, String s, int len, Charset cs) {
        byte[] src = s == null ? new byte[0] : s.getBytes(cs);
        if (src.length >= len) {
            // 超长，截断
            buf.writeBytes(src, 0, len);
            return;
        }
        // 写入完整字符串
        buf.writeBytes(src);
        // 不足补0x00
        for (int i = src.length; i < len; i++) {
            buf.writeByte(0x00);
        }
    }
}
