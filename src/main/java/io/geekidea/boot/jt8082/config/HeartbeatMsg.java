package io.geekidea.boot.jt8082.config;

import io.geekidea.boot.jt8082.codec.DataPacket;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
public class HeartbeatMsg extends DataPacket {
    // bodyLen = 0
}
