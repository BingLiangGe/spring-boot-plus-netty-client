package io.geekidea.boot.jt8082.protocol;

import io.geekidea.boot.jt8082.constant.JT808Const;
import io.geekidea.boot.jt8082.util.Jt808UtilSim;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufAllocator;
import io.netty.buffer.Unpooled;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 直接构造 JT808 原始帧（含 0x7E 包头包尾、转义、XOR 校验）
 * 适配你服务端的 JT808Decoder/JT808Encoder：
 * - 校验：XOR 全包（不含校验位），校验位放最后
 * - 转义：0x7E->7D02, 0x7D->7D01
 * - 包头包尾：0x7E
 * - 头部长度：12（msgId2 + bodyProps2 + phone6 + flowId2）
 */
public final class Jt808RawBuilder {

    private Jt808RawBuilder() {}

    private static final AtomicInteger FLOW_ID = new AtomicInteger(1);

    private static int nextFlowId() {
        return FLOW_ID.getAndIncrement() & 0xFFFF;
    }

    /** 心跳 0x0002，无 body */
    public static ByteBuf buildHeartbeat0002(ByteBufAllocator alloc, String imei) {
        int msgId = JT808Const.TERMINAL_MSG_HEARTBEAT; // 0x0002
        byte[] phone6 = Jt808UtilSim.imeiToPhoneBCD6(imei);
        int flowId = nextFlowId();

        // header(12) + body(0)
        ByteBuf raw = alloc.buffer(12);
        // msgId(2) bodyProps(2) 先写占位，后写真实
        raw.writeShort(msgId);
        raw.writeShort(0); // bodyProps，bodyLen=0
        raw.writeBytes(phone6);
        raw.writeShort(flowId);

        // 追加 checksum
        byte cs = Jt808UtilSim.xorSum(raw);
        raw.writeByte(cs);

        // 转义 + 包头包尾
        return escapeAndFrame(raw);
    }

    /** 鉴权 0x0102，body=鉴权码字符串（你可按你们服务端规则替换） */
    public static ByteBuf buildAuth0102(ByteBufAllocator alloc, String imei, String authCode) {
        int msgId = JT808Const.TERMINAL_MSG_AUTH; // 0x0102
        byte[] phone6 = Jt808UtilSim.imeiToPhoneBCD6(imei);
        int flowId = nextFlowId();

        byte[] body = authCode == null ? new byte[0] : authCode.getBytes(StandardCharsets.UTF_8);
        int bodyLen = body.length;

        // bodyProps：低 10bit 是 bodyLen
        int bodyProps = (bodyLen & 0x3FF);

        ByteBuf raw = alloc.buffer(12 + bodyLen + 1);
        raw.writeShort(msgId);
        raw.writeShort(bodyProps);
        raw.writeBytes(phone6);
        raw.writeShort(flowId);
        if (bodyLen > 0) raw.writeBytes(body);

        byte cs = Jt808UtilSim.xorSum(raw);
        raw.writeByte(cs);

        return escapeAndFrame(raw);
    }

    /** 转义 + 0x7E 包头包尾 */
    private static ByteBuf escapeAndFrame(ByteBuf rawNoFrame) {
        try {
            byte[] escaped = Jt808UtilSim.escape(rawNoFrame);
            byte[] framed = new byte[escaped.length + 2];
            framed[0] = JT808Const.PKG_DELIMITER; // 0x7E
            System.arraycopy(escaped, 0, framed, 1, escaped.length);
            framed[framed.length - 1] = JT808Const.PKG_DELIMITER;
            return Unpooled.wrappedBuffer(framed);
        } finally {
            rawNoFrame.release();
        }
    }
}
