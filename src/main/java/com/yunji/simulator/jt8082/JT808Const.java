package com.yunji.simulator.jt8082;

import java.nio.charset.Charset;

/**
 * JT808 协议常量
 */
public class JT808Const {

    // JT808 默认 GBK
    public static final Charset DEFAULT_CHARSET = Charset.forName("GBK");

    // 0x7E 帧分隔符
    public static final byte PKG_DELIMITER = 0x7e;

    // 终端上行
    public static final short TERMINAL_RESP_COMMON   = 0x0001; // 终端通用应答
    public static final short TERMINAL_MSG_HEARTBEAT = 0x0002; // 心跳
    public static final short TERMINAL_MSG_LOGOUT    = 0x0003; // 注销
    public static final short TERMINAL_MSG_REGISTER  = 0x0100; // 注册
    public static final short TERMINAL_MSG_AUTH      = 0x0102; // 鉴权
    public static final short TERMINAL_MSG_LOCATION  = 0x0200; // 位置

    public static final short TERMINAL_MSG_REPORT = (short) 0x0900; // 上报（你们自定义）
    public static final short TERMINAL_MSG_TRANS  = (short) 0x8900; // 下发（你们自定义：服务端->终端）

    // 服务端下行
    public static final short SERVER_RESP_COMMON   = (short) 0x8001; // 通用应答（服务端->终端）
    public static final short SERVER_RESP_REGISTER = (short) 0x8100; // 注册应答（服务端->终端）
}
