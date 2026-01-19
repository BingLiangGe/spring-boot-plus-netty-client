package com.yunji.simulator.jt8082;

/**
 * Luhn：计算 IMEI 第 15 位校验码
 */
public class Luhn {

    /**
     * 传入 14 位数字字符串，返回校验位（0~9）
     */
    public static int calculateCheckDigit(String imei14) {
        if (imei14 == null || imei14.length() != 14) {
            throw new IllegalArgumentException("IMEI(14) length must be 14, got=" + imei14);
        }
        int sum = 0;
        for (int i = 0; i < imei14.length(); i++) {
            int digit = imei14.charAt(i) - '0';
            // 你原工程的实现：i%2!=0 做倍增（保持一致）
            if (i % 2 != 0) {
                digit *= 2;
                if (digit > 9) digit -= 9;
            }
            sum += digit;
        }
        return (10 - (sum % 10)) % 10;
    }
}
