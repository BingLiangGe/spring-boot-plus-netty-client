package com.yunji.simulator.jt8082;

/**
 * 模拟器配置
 */
public class SimulatorConfig {

    // 服务端地址
    public String host = "117.21.14.222";
    public int port = 62522;

    // 模拟设备数量
    public int deviceCount = 1000;

    // 连接节流：每个连接间隔多少毫秒（避免瞬时把服务器 SYN 打爆）
    public int connectIntervalMs = 5;

    // 心跳间隔（秒）
    public int heartbeatSeconds = 30;

    // 注册包里的字段（你可按你们业务改）
    public short provinceId = 44;
    public short cityId = 3;
    public String manufacturer = "YUNJI";     // 5字节（不足补0）
    public String terminalType = "HYGIENE1";  // 8字节（不足补0）
    public byte plateColor = 0;
}
