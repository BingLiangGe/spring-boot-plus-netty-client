package io.geekidea.boot.jt8082;

import java.nio.charset.Charset;

/**
 * JT808协议常量类
 * 定义了JT808协议中使用的各种常量，包括字符集、帧分隔符和消息ID等
 */
public class JT808Const {

    /** JT808协议默认字符集：GBK */
    public static final Charset DEFAULT_CHARSET = Charset.forName("GBK");

    /** 数据包分隔符：0x7E */
    public static final byte PKG_DELIMITER = 0x7e;

    // ---------------- 终端上行消息ID ----------------
    /** 终端通用应答消息ID：0x0001 */
    public static final short TERMINAL_RESP_COMMON   = 0x0001;
    /** 心跳消息ID：0x0002 */
    public static final short TERMINAL_MSG_HEARTBEAT = 0x0002;
    /** 注销消息ID：0x0003 */
    public static final short TERMINAL_MSG_LOGOUT    = 0x0003;
    /** 注册消息ID：0x0100 */
    public static final short TERMINAL_MSG_REGISTER  = 0x0100;
    /** 鉴权消息ID：0x0102 */
    public static final short TERMINAL_MSG_AUTH      = 0x0102;
    /** 位置信息消息ID：0x0200 */
    public static final short TERMINAL_MSG_LOCATION  = 0x0200;
    /** 上报消息ID（自定义）：0x0900 */
    public static final short TERMINAL_MSG_REPORT = (short) 0x0900;
    /** 下发消息ID（自定义：服务端->终端）：0x8900 */
    public static final short TERMINAL_MSG_TRANS  = (short) 0x8900;

    // ---------------- 服务端下行消息ID ----------------
    /** 服务端通用应答消息ID：0x8001 */
    public static final short SERVER_RESP_COMMON   = (short) 0x8001;
    /** 服务端注册应答消息ID：0x8100 */
    public static final short SERVER_RESP_REGISTER = (short) 0x8100;
}
