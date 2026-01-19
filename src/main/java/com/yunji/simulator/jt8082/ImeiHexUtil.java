package com.yunji.simulator.jt8082;

public class ImeiHexUtil {

    /**
     * 14位数字字符串 -> 转 16进制并压缩成 12位（6字节）
     *
     * 逻辑与服务端一致：
     * 1) Long.parseLong(numStr)
     * 2) toHexString -> 大写
     * 3) 左补0到12位
     * 4) 截取前12位
     */
    public static String convertToHexAndCompress(String numStr) {
        long num = Long.parseLong(numStr);
        String hexStr = Long.toHexString(num).toUpperCase();
        if (hexStr.length() < 12) {
            hexStr = String.format("%12s", hexStr).replace(' ', '0');
        }
        return hexStr.substring(0, 12);
    }

    /**
     * 12位 hex -> 6字节
     */
    public static byte[] hexStringToByteArray(String hexStr) {
        int length = hexStr.length();
        byte[] byteArray = new byte[length / 2];

        for (int i = 0; i < length; i += 2) {
            byteArray[i / 2] = (byte) ((Character.digit(hexStr.charAt(i), 16) << 4)
                    + Character.digit(hexStr.charAt(i + 1), 16));
        }

        return byteArray;
    }

    /**
     * 6字节 -> 12位 hex（大写）
     */
    public static String byteToHexString(byte[] bytes) {
        StringBuilder hexString = new StringBuilder();
        for (byte b : bytes) {
            hexString.append(String.format("%02X", b));
        }
        return hexString.toString();
    }

    /**
     * 12位 hex -> 14位数字字符串（Long.parseLong(16)）
     */
    public static String hexStrToStr(String hexString) {
        return String.valueOf(Long.parseLong(hexString, 16));
    }
}
