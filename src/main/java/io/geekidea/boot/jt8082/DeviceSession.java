package io.geekidea.boot.jt8082;

import java.util.concurrent.atomic.AtomicInteger;

public class DeviceSession {


    /**
     * 设备唯一标识（对应 t_container.chip_imei）
     */
    private String imei;

    /**
     * 芯片 SN（对应 t_container.chip_sn）
     */
    private String sn;

    /**
     * 二维码（对应 t_container.qrcode / tl_device_bind_record.qr_code）
     */
    private String qrCode;

    public DeviceSession(String imei, String sn, String qrCode) {
        this.imei = imei;
        this.sn = sn;
        this.qrCode = qrCode;
    }

    public enum State {
        INIT,       // 刚连接
        REGISTERED, // 已收到 0x8100 并拿到鉴权码
        AUTHED      // 鉴权成功（通常会收到 0x8001 成功）
    }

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

    public void setImei(String imei) {
        this.imei = imei;
    }

    public String getSn() {
        return sn;
    }

    public void setSn(String sn) {
        this.sn = sn;
    }

    public String getQrCode() {
        return qrCode;
    }

    public void setQrCode(String qrCode) {
        this.qrCode = qrCode;
    }

    public AtomicInteger getFlowId() {
        return flowId;
    }
}
