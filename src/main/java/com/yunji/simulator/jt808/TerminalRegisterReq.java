package com.yunji.simulator.jt808;

import com.yunji.hygiene.constant.JT808Const;
import com.yunji.hygiene.entity.domain.DataPacket;
import io.netty.buffer.ByteBuf;

import java.nio.charset.Charset;

/**
 * 终端上行注册（0x0100）
 * 体格式需与服务端 RegisterMsg.parseBody 对齐：
 * 省域ID(2) + 市县域ID(2) + 制造商ID(5) + 终端型号(8) + 终端ID(7) + 车牌颜色(1) + 车牌(变长GBK)
 */
public class TerminalRegisterReq extends DataPacket {

    private final short provinceId;
    private final short cityId;
    private final String manufacturerId; // 5
    private final String terminalType;   // 8
    private final String terminalId;     // 7
    private final byte plateColor;       // 1
    private final String plateNo;        // 变长

    public TerminalRegisterReq(DeviceSession session) {
        this.provinceId = 44; // 广东示例
        this.cityId = 3;

        this.manufacturerId = "YUNJI";    // 5字节
        this.terminalType = "HYGIENE1";   // 8字节

        // 终端ID 7字节（你按实际填，这里简单取 imei 后7位）
        String imei = session.getImei();
        this.terminalId = imei.substring(Math.max(0, imei.length() - 7));

        this.plateColor = 0;
        this.plateNo = "TEST" + this.terminalId;

        // header
        this.getHeader().setMsgId(JT808Const.TERMINAL_MSG_REGISTER);
        this.getHeader().setImei(session.getImei());
        this.getHeader().setFlowId(session.nextFlowId());
    }

    @Override
    public ByteBuf toByteBufMsg() {
        // 先写 header（占位4字节 + imei(6) + flowId(2)）
        ByteBuf bb = super.toByteBufMsg();

        Charset cs = JT808Const.DEFAULT_CHARSET;

        // body
        bb.writeShort(provinceId);
        bb.writeShort(cityId);

        writeFixed(bb, manufacturerId, 5, cs);
        writeFixed(bb, terminalType, 8, cs);
        writeFixed(bb, terminalId, 7, cs);

        bb.writeByte(plateColor);

        byte[] plateBytes = plateNo.getBytes(cs);
        bb.writeBytes(plateBytes);

        return bb;
    }

    private static void writeFixed(ByteBuf buf, String s, int len, Charset cs) {
        byte[] src = s == null ? new byte[0] : s.getBytes(cs);
        if (src.length >= len) {
            buf.writeBytes(src, 0, len);
        } else {
            buf.writeBytes(src);
            for (int i = src.length; i < len; i++) {
                buf.writeByte(0x00);
            }
        }
    }
}
