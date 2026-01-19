package com.yunji.simulator.jt808;

import com.yunji.hygiene.util.Luhn;

import java.util.ArrayList;
import java.util.List;

public class DeviceIdGenerator {

    /**
     * 生成 N 个唯一 IMEI（15位：14位主体 + 1位 Luhn 校验位）
     */
    public static List<String> generateImeis(int count) {
        List<String> list = new ArrayList<>(count);

        String tacPrefix = "86013707"; // 8位（可换）
        int serialLen = 6;             // 还需要 6位 -> 14位

        int max = (int) Math.pow(10, serialLen);

        for (int i = 0; i < count; i++) {
            String serial = String.format("%0" + serialLen + "d", i % max);
            String body14 = tacPrefix + serial;

            // ✅ 你工程里存在的方法
            int check = Luhn.calculateCheckDigit(body14);

            list.add(body14 + check);
        }
        return list;
    }
}
