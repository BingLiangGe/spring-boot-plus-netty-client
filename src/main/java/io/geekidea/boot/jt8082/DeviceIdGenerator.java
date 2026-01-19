package io.geekidea.boot.jt8082;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 生成模拟设备的 imei/sn/qrCode
 *
 * 注意：
 * - ImeiUtil.validateImei 通常要求纯数字且长度 15
 * - 所以这里 IMEI 按 15 位纯数字生成（更贴合真实）
 */
public class DeviceIdGenerator {

    private static final SecureRandom R = new SecureRandom();
    private static final String ALPHANUM = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    /**
     * ✅ 生成 N 个 IMEI（纯数字 15 位，且唯一）
     * 你原来的调用：DeviceIdGenerator.generateImeis(cfg.deviceCount)
     */
    public static List<String> generateImeis(int count) {
        checkCount(count);

        Set<String> usedImei = new HashSet<>(count * 2);
        List<String> list = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            list.add(uniqueImei(usedImei));
        }
        return list;
    }

    /**
     * ✅ 生成 N 个 SN（唯一）
     */
    public static List<String> generateSns(int count) {
        checkCount(count);

        Set<String> usedSn = new HashSet<>(count * 2);
        List<String> list = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            list.add(uniqueSn(usedSn));
        }
        return list;
    }

    /**
     * ✅ 生成 N 个 QRCode（唯一）
     */
    public static List<String> generateQrCodes(int count) {
        checkCount(count);

        Set<String> usedQr = new HashSet<>(count * 2);
        List<String> list = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            list.add(uniqueQr(usedQr));
        }
        return list;
    }

    /**
     * 生成 N 个设备会话（imei/sn/qrCode 全唯一）
     */
    public static List<DeviceSession> generateSessions(int count) {
        checkCount(count);

        Set<String> usedImei = new HashSet<>(count * 2);
        Set<String> usedSn = new HashSet<>(count * 2);
        Set<String> usedQr = new HashSet<>(count * 2);

        List<DeviceSession> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String imei = uniqueImei(usedImei);
            String sn = uniqueSn(usedSn);
            String qr = uniqueQr(usedQr);

            list.add(new DeviceSession(imei, sn, qr));
        }
        return list;
    }

    /**
     * 生成 15 位数字 IMEI（例：8601370xxxxxxxx）
     */
    private static String uniqueImei(Set<String> used) {
        while (true) {
            String prefix = "8601370";  // 7 位前缀（你示例里常见）
            String tail = randomDigits(8); // 8 位 -> 总共 15 位
            String imei = prefix + tail;
            if (used.add(imei)) return imei;
        }
    }

    /**
     * 生成 SN（例：MPY24EU03042922 风格，模拟就用随机）
     */
    private static String uniqueSn(Set<String> used) {
        while (true) {
            String sn = "MPY" + randomAlnum(13);
            if (used.add(sn)) return sn;
        }
    }

    /**
     * 生成二维码（例：1S4WP3542617AAAA 风格）
     */
    private static String uniqueQr(Set<String> used) {
        while (true) {
            String qr = "1S4WP" + randomAlnum(11);
            if (used.add(qr)) return qr;
        }
    }

    private static String randomDigits(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(R.nextInt(10));
        }
        return sb.toString();
    }

    private static String randomAlnum(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(ALPHANUM.charAt(R.nextInt(ALPHANUM.length())));
        }
        return sb.toString();
    }

    private static void checkCount(int count) {
        if (count <= 0) {
            throw new IllegalArgumentException("count must be > 0, but got: " + count);
        }
        // 如果你担心 while(true) 生成唯一值的性能，也可以限制最大值
        // if (count > 5_000_000) throw new IllegalArgumentException("count too large: " + count);
    }
}
