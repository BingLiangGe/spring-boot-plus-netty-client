package io.geekidea.boot.jt8082;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 设备ID生成器
 * 用于生成模拟设备的IMEI、SN和二维码
 * 
 * 注意事项：
 * - IMEI通常要求纯数字且长度为15位
 * - 生成的所有ID保证唯一
 */
public class DeviceIdGenerator {

    /** 安全随机数生成器，用于生成随机ID */
    private static final SecureRandom R = new SecureRandom();
    /** 用于生成字母数字组合的字符集 */
    private static final String ALPHANUM = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    /**
     * 生成指定数量的唯一IMEI
     * IMEI格式：15位纯数字
     * 
     * @param count 要生成的IMEI数量
     * @return 唯一IMEI列表
     */
    public static List<String> generateImeis(int count) {
        checkCount(count);

        // 使用Set确保唯一性
        Set<String> usedImei = new HashSet<>(count * 2);
        List<String> list = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            list.add(uniqueImei(usedImei));
        }
        return list;
    }

    /**
     * 生成指定数量的唯一SN
     * 
     * @param count 要生成的SN数量
     * @return 唯一SN列表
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
     * 生成指定数量的唯一二维码
     * 
     * @param count 要生成的二维码数量
     * @return 唯一二维码列表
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
     * 生成指定数量的设备会话
     * 每个会话包含唯一的IMEI、SN和二维码
     * 
     * @param count 要生成的设备会话数量
     * @return 设备会话列表
     */
    public static List<DeviceSession> generateSessions(int count) {
        checkCount(count);

        // 使用三个Set分别确保IMEI、SN和二维码的唯一性
        Set<String> usedImei = new HashSet<>(count * 2);
        Set<String> usedSn = new HashSet<>(count * 2);
        Set<String> usedQr = new HashSet<>(count * 2);

        List<DeviceSession> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // 生成唯一IMEI
            String imei = uniqueImei(usedImei);
            // 生成唯一SN
            String sn = uniqueSn(usedSn);
            // 生成唯一二维码
            String qr = uniqueQr(usedQr);

            // 创建设备会话并添加到列表
            list.add(new DeviceSession(imei, sn, qr));
        }
        return list;
    }

    /**
     * 生成唯一的15位数字IMEI
     * 格式：8601370xxxxxxxx（7位前缀 + 8位随机数字）
     * 
     * @param used 已使用的IMEI集合，用于确保唯一性
     * @return 唯一IMEI
     */
    private static String uniqueImei(Set<String> used) {
        while (true) {
            String prefix = "8601370";  // 7位前缀（常见的设备制造商前缀）
            String tail = randomDigits(8); // 8位随机数字 -> 总共15位
            String imei = prefix + tail;
            // 利用Set的add方法判断是否唯一，唯一则返回
            if (used.add(imei)) return imei;
        }
    }

    /**
     * 生成唯一SN
     * 格式：MPY + 13位随机字母数字组合
     * 
     * @param used 已使用的SN集合，用于确保唯一性
     * @return 唯一SN
     */
    private static String uniqueSn(Set<String> used) {
        while (true) {
            String sn = "MPY" + randomAlnum(13);
            if (used.add(sn)) return sn;
        }
    }

    /**
     * 生成唯一二维码
     * 格式：1S4WP + 11位随机字母数字组合
     * 
     * @param used 已使用的二维码集合，用于确保唯一性
     * @return 唯一二维码
     */
    private static String uniqueQr(Set<String> used) {
        while (true) {
            String qr = "1S4WP" + randomAlnum(11);
            if (used.add(qr)) return qr;
        }
    }

    /**
     * 生成指定长度的随机数字字符串
     * 
     * @param n 要生成的字符串长度
     * @return 随机数字字符串
     */
    private static String randomDigits(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(R.nextInt(10));
        }
        return sb.toString();
    }

    /**
     * 生成指定长度的随机字母数字字符串
     * 
     * @param n 要生成的字符串长度
     * @return 随机字母数字字符串
     */
    private static String randomAlnum(int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) {
            sb.append(ALPHANUM.charAt(R.nextInt(ALPHANUM.length())));
        }
        return sb.toString();
    }

    /**
     * 检查生成数量是否合法
     * 
     * @param count 生成数量
     * @throws IllegalArgumentException 如果数量小于等于0
     */
    private static void checkCount(int count) {
        if (count <= 0) {
            throw new IllegalArgumentException("count must be > 0, but got: " + count);
        }
        // 如果你担心 while(true) 生成唯一值的性能，也可以限制最大值
        // if (count > 5_000_000) throw new IllegalArgumentException("count too large: " + count);
    }
}
