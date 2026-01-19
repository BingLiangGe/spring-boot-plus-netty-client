package com.yunji.simulator.jt808;

import java.util.concurrent.TimeUnit;

/**
 * 模拟器配置
 */
public class SimulatorConfig {

    /** 服务端地址 */
    public String host = "117.21.14.222";
    /** 服务端端口 */
    public int port = 62522;

    /** 模拟终端数量 */
    public int deviceCount = 1000;

    /** 连接节流：每隔多少毫秒启动一个连接（建议 10~50ms） */
    public int connectIntervalMs = 20;

    /** 心跳周期（秒） */
    public int heartBeatSeconds = 30;

    /** 连接超时（毫秒） */
    public int connectTimeoutMs = 8000;

    /** frame 最大长度（防止异常包撑爆内存） */
    public int maxFrameLength = 2048;

    /** 是否打印收发 hex（1000 连接时建议关闭或抽样打印，否则控制台会爆） */
    public boolean printHex = false;

    /** 是否打印每个连接成功日志（1000 连接建议 false 或抽样） */
    public boolean printConnectLog = true;

    /** 抽样打印：每 N 台打印一次（例如 50） */
    public int sampleLogEveryN = 50;

    /** 写空闲心跳（可选，建议不用 IdleState 了，统一用 schedule 发心跳更可控） */
    public boolean enableIdleHeartbeat = false;
    public int writerIdleSeconds = 30;

    public TimeUnit unit() {
        return TimeUnit.SECONDS;
    }
}
