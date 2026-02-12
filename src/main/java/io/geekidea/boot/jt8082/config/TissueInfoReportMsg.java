package io.geekidea.boot.jt8082.config;

import io.netty.buffer.ByteBuf;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class TissueInfoReportMsg extends ReportMsg {

    /**
     * 你日志 JSON：
     * eventId(4) + sleepMode(1) + outLimitStatus(1) + inLimitStatus(1)
     * + distanceMsb(1) + distanceLsb(1) + battleLevel(1)
     * + lockStatus(1) + tissueStatus(1) + rssi(1)
     * = 4 + 9 = 13
     */
    private int eventId;

    private byte sleepMode;       // 0/1
    private byte outLimitStatus;  // 0/1
    private byte inLimitStatus;   // 0/1
    private byte distanceMsb;     // 0
    private byte distanceLsb;     // 0
    private byte battleLevel;     // 0..100
    private byte lockStatus;      // 0/1
    private byte tissueStatus;    // 0/1
    private byte rssi;            // 0..5

    public TissueInfoReportMsg() {
        setMessageType((byte) 7);
        setMessageLength(13);
        setPackageLength((short) 13);
    }

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        bb.writeInt(eventId);
        bb.writeByte(sleepMode);
        bb.writeByte(outLimitStatus);
        bb.writeByte(inLimitStatus);
        bb.writeByte(distanceMsb);
        bb.writeByte(distanceLsb);
        bb.writeByte(battleLevel);
        bb.writeByte(lockStatus);
        bb.writeByte(tissueStatus);
        bb.writeByte(rssi);
        return bb;
    }
}
