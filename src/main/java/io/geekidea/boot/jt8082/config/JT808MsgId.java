package io.geekidea.boot.jt8082.config;

public interface JT808MsgId {

    // 终端 -> 平台
    short TERMINAL_REGISTER = (short) 0x0100;
    short TERMINAL_AUTH     = (short) 0x0102;
    short TERMINAL_HEARTBEAT= (short) 0x0002;

    // 平台 -> 终端
    short PLATFORM_COMMON_RESP = (short) 0x8001;
    short PLATFORM_TRANSPARENT = (short) 0x8900;

    // 你这里用 0x0900 承载“上报透传（4/7）”
    short TERMINAL_REPORT_0900 = (short) 0x0900;
}
