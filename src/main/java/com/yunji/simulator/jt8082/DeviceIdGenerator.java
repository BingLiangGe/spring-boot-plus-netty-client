package com.yunji.simulator.jt8082;

import com.yunji.simulator.jt8082.Luhn;

import java.util.ArrayList;
import java.util.List;

/**
 * 生成终端 IMEI（15 位，带 Luhn 校验位）
 */
public class DeviceIdGenerator {

    /**
     * 生成 N 个唯一 IMEI
     */
    public static List<String> generateImeis(int count) {
        List<String> list = new ArrayList<>(count);

        // 你可换成你们真实 TAC（前 8 位）
        String tacPrefix = "86013707";
        int serialLen = 6; // 14位主体剩余 6 位

        int mod = (int) Math.pow(10, serialLen);

        for (int i = 0; i < count; i++) {
            String serial = String.format("%0" + serialLen + "d", i % mod);
            String body14 = tacPrefix + serial;
            int check = Luhn.calculateCheckDigit(body14);
            list.add(body14 + check);
        }
        return list;
    }
}
