package io.geekidea.boot.jt8082.config;

import io.geekidea.boot.jt8082.codec.DataPacket;
import io.netty.buffer.ByteBuf;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.nio.charset.StandardCharsets;

@EqualsAndHashCode(callSuper = true)
@Data
public class AuthMsg extends DataPacket {

    /**
     * 你日志里就是 19字节 ASCII：
     * 30313233343536373839383736353433323130
     * => "0123456789876543210"
     */
    private String authCode = "0123456789876543210";

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        byte[] bytes = authCode.getBytes(StandardCharsets.US_ASCII);
        bb.writeBytes(bytes);
        return bb;
    }
}
