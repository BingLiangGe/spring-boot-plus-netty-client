package com.yunji.simulator.jt808;

import java.util.concurrent.atomic.AtomicInteger;

public class DeviceSession {

    private final String imei;
    private final AtomicInteger flowSeq = new AtomicInteger(0);

    /** 注册应答 0x8100 下发的鉴权码（比如 SUCCESS / token） */
    private volatile String authCode;

    /** 是否完成鉴权 */
    private volatile boolean authed;

    public DeviceSession(String imei) {
        this.imei = imei;
    }

    public String getImei() {
        return imei;
    }

    public short nextFlowId() {
        // 0~65535 循环
        int v = flowSeq.incrementAndGet() & 0xFFFF;
        return (short) v;
    }

    public String getAuthCode() {
        return authCode;
    }

    public void setAuthCode(String authCode) {
        this.authCode = authCode;
    }

    public boolean isAuthed() {
        return authed;
    }

    public void setAuthed(boolean authed) {
        this.authed = authed;
    }
}
