package com.yunji.simulator.jt8082;

public class ImeiUtil {

    /**
     * 校验 IMEI：必须 15位
     */
    public static void validateImei(String imei) {
        if (imei == null || imei.length() != 15) {
            throw new IllegalArgumentException("imei length must be 15, got=" + imei);
        }
    }

    /**
     * 6字节 -> 15位 IMEI
     * 逻辑：6字节 -> 12位hex -> 14位数字串 -> + Luhn 校验位
     */
    public static String byteToImei(byte[] bytes) {
        String hexString = ImeiHexUtil.byteToHexString(bytes);
        String str = ImeiHexUtil.hexStrToStr(hexString);  // 14位数字串
        return str + Luhn.calculateCheckDigit(str);
    }

    /**
     * 15位 IMEI -> 6字节
     * 逻辑：取前14位 -> 转hex压缩12位 -> 6字节
     */
    public static byte[] imeiToByte(String imei) {
        validateImei(imei);
        String imei14 = imei.substring(0, 14);
        String hex = ImeiHexUtil.convertToHexAndCompress(imei14);
        return ImeiHexUtil.hexStringToByteArray(hex);
    }
}
