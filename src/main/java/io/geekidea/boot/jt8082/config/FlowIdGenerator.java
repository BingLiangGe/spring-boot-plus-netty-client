package io.geekidea.boot.jt8082.config;

import java.util.concurrent.atomic.AtomicInteger;

public class FlowIdGenerator {

    private final AtomicInteger seq = new AtomicInteger(0);

    public short next() {
        int v = seq.incrementAndGet();
        // 1..65535 循环
        v = v & 0xFFFF;
        if (v == 0) v = 1;
        return (short) v;
    }
}
