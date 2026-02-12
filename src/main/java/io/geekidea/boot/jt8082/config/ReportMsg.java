package io.geekidea.boot.jt8082.config;

import io.geekidea.boot.jt8082.codec.DataPacket;
import io.netty.buffer.ByteBuf;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Data
public class ReportMsg extends DataPacket {

    /**
     * 透传消息类型（1字节）
     * 你日志：4=版本，7=状态
     */
    private byte messageType;

    /**
     * 消息总长度（4字节）——指“业务包长度”
     * 你日志：版本=23，状态=13
     */
    private int messageLength;

    /**
     * 包信息长度（2字节）——同上（你日志里也等于 messageLength）
     */
    private short packageLength;

    @Override
    public ByteBuf toByteBufMsg() {
        ByteBuf bb = super.toByteBufMsg();
        bb.writeByte(messageType);
        bb.writeInt(messageLength);
        bb.writeShort(packageLength);
        return bb;
    }
}
