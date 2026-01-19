package com.yunji.simulator.jt8082;

import java.util.concurrent.atomic.AtomicInteger;

public class DeviceSession {

    public enum State {
        INIT,       // 刚连接
        REGISTERED, // 已收到 0x8100 并拿到鉴权码
        AUTHED      // 鉴权成功（通常会收到 0x8001 成功）
    }

    private final String imei;
    private final AtomicInteger flowId = new AtomicInteger(1);

    private volatile String authCode;
    private volatile State state = State.INIT;

    public DeviceSession(String imei) {
        this.imei = imei;
    }

    public String getImei() {
        return imei;
    }

    public short nextFlowId() {
        int v = flowId.getAndIncrement();
        if (v > 0xFFFF) {
            flowId.set(1);
            v = flowId.getAndIncrement();
        }
        return (short) (v & 0xFFFF);
    }

    public String getAuthCode() {
        return authCode;
    }

    public void setAuthCode(String authCode) {
        this.authCode = authCode;
    }

    public State getState() {
        return state;
    }

    public void setState(State state) {
        this.state = state;
    }
}
