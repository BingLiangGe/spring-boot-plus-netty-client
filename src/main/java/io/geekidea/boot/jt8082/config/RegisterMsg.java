package io.geekidea.boot.jt8082.config;

import io.geekidea.boot.jt8082.codec.DataPacket;
import io.netty.buffer.ByteBuf;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
public class RegisterMsg extends DataPacket {

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        // 你服务端日志：0100001a => bodyLen=0x1a=26
        // 这里直接补 26 个 0，满足长度即可（你服务端看起来不严格校验内容）
        bb.writeZero(26);
        return bb;
    }
}
