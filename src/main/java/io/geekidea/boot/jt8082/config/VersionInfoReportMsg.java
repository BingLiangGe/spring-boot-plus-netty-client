package io.geekidea.boot.jt8082.config;

import io.netty.buffer.ByteBuf;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.nio.charset.StandardCharsets;

@EqualsAndHashCode(callSuper = true)
@Data
public class VersionInfoReportMsg extends ReportMsg {

    /**
     * 固定 23 字节 ASCII
     */
    private String version;

    public VersionInfoReportMsg() {
        // messageType=4, messageLength=23, packageLength=23
        setMessageType((byte) 4);
        setMessageLength(23);
        setPackageLength((short) 23);
    }

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        bb.writeBytes(fixedAscii(version, 23));
        return bb;
    }

    private static byte[] fixedAscii(String s, int len) {
        byte[] raw = (s == null ? "" : s).getBytes(StandardCharsets.US_ASCII);
        byte[] out = new byte[len];
        int n = Math.min(raw.length, len);
        System.arraycopy(raw, 0, out, 0, n);
        // 不足自动补 0
        return out;
    }
}
