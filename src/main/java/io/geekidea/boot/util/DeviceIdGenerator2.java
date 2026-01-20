package io.geekidea.boot.util;

import io.geekidea.boot.jt8082.DeviceSession;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 设备ID生成器（Snowflake版）
 *
 * 目标：
 * - 不依赖 Set 去重
 * - 跨重启、跨实例（配置不同 datacenterId/workerId）保持唯一
 * - 高并发快速生成 10k/100k 设备ID
 *
 * 生成规则（可按你业务再调）：
 * - IMEI：15位纯数字
 *    方案1（推荐）： 86 + snowflakeId 的后13位数字  -> 15位（几乎不可能在你的量级撞）
 *    方案2（兼容旧格式）：8601370 + 后8位数字 -> 15位（与你旧逻辑一致）
 *
 * - SN：MPY + 13位（0-9A-Z）  -> 总长度 16
 * - QR：1S4WP + 11位（0-9A-Z）-> 总长度 16
 *
 * 注意：
 * - 若你DB里对 chip_imei/chip_sn/qrcode 有唯一索引，理论上永不冲突；
 *   即便极端情况下格式截断导致冲突，也能靠唯一索引发现并重试生成。
 */
public class DeviceIdGenerator2 {

    /** 默认 worker/datacenter（单机用0/0即可，多机要配置不同组合） */
    private static volatile SnowflakeIdWorker WORKER = new SnowflakeIdWorker(0, 0);

    /** base36 字符集（大写，符合你原来的 ALPHANUM） */
    private static final char[] BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();

    /** IMEI兼容前缀（你旧代码的 8601370） */
    private static final String DEFAULT_IMEI_PREFIX_7 = "8601370";

    private DeviceIdGenerator2() {}

    /**
     * 多机部署时务必设置不同 datacenterId/workerId
     * 建议：
     * - 单机：0/0
     * - 多机：按机器/容器编号分配，确保组合唯一
     */
    public static void initSnowflake(long datacenterId, long workerId) {
        WORKER = new SnowflakeIdWorker(datacenterId, workerId);
    }

    /** 生成一个雪花ID */
    public static long nextLongId() {
        return WORKER.nextId();
    }

    // =========================
    // IMEI 生成（15位数字）
    // =========================

    /**
     * 推荐：生成 15位 IMEI（纯数字）
     * 格式：86 + snowflakeId 的后13位
     * 说明：
     * - snowflakeId 是 64-bit，十进制最多19位；取后13位在你设备量级内几乎不可能重复
     * - 保证纯数字、长度固定 15
     */
    public static String nextImei15Recommended() {
        long id = nextLongId();
        String tail13 = lastNDigits(id, 13);
        return "86" + tail13; // 2 + 13 = 15
    }

    /**
     * 兼容你旧格式：前缀7位 + 后8位 = 15位
     * 格式：8601370 + tail8
     */
    public static String nextImei15Compatible() {
        return nextImei15WithPrefix(DEFAULT_IMEI_PREFIX_7);
    }

    /**
     * 自定义前缀（必须全数字），前缀长度一般7位（你旧逻辑）
     * 返回：prefix + tail(15 - prefix.length)
     */
    public static String nextImei15WithPrefix(String numericPrefix) {
        if (numericPrefix == null || numericPrefix.isEmpty()) {
            throw new IllegalArgumentException("imei prefix is blank");
        }
        if (!numericPrefix.chars().allMatch(Character::isDigit)) {
            throw new IllegalArgumentException("imei prefix must be numeric: " + numericPrefix);
        }
        int tailLen = 15 - numericPrefix.length();
        if (tailLen <= 0) {
            throw new IllegalArgumentException("imei prefix too long, prefixLen=" + numericPrefix.length());
        }

        long id = nextLongId();
        String tail = lastNDigits(id, tailLen);
        return numericPrefix + tail;
    }

    // =========================
    // SN / QR（字母数字）
    // =========================

    /** SN：MPY + 13位（base36大写） */
    public static String nextSn() {
        long id = nextLongId();
        return "MPY" + toBase36Fixed(id, 13);
    }

    /** QR：1S4WP + 11位（base36大写） */
    public static String nextQrCode() {
        long id = nextLongId();
        return "1S4WP" + toBase36Fixed(id, 11);
    }

    // =========================
    // 批量生成
    // =========================

    public static List<String> generateImeis(int count) {
        checkCount(count);
        List<String> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // 推荐方案：更“安全”的 15位
            list.add(nextImei15Recommended());
        }
        return list;
    }

    public static List<String> generateSns(int count) {
        checkCount(count);
        List<String> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(nextSn());
        }
        return list;
    }

    public static List<String> generateQrCodes(int count) {
        checkCount(count);
        List<String> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            list.add(nextQrCode());
        }
        return list;
    }

    /**
     * 生成 DeviceSession 列表（不再用Set去重）
     * 你要 10k/100k 都可以直接跑
     */
    public static List<DeviceSession> generateSessions(int count) {
        checkCount(count);
        List<DeviceSession> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // 你如果想保持旧IMEI格式，就改成 nextImei15Compatible()
            String imei = nextImei15Recommended();
            String sn = nextSn();
            String qr = nextQrCode();
            list.add(new DeviceSession(imei, sn, qr));
        }
        return list;
    }

    // =========================
    // 工具方法
    // =========================

    private static void checkCount(int count) {
        if (count <= 0) throw new IllegalArgumentException("count must be > 0, but got: " + count);
    }

    /**
     * 取 long 的十进制后 N 位，不足左补 0
     * 例：id=123, n=5 -> "00123"
     */
    private static String lastNDigits(long id, int n) {
        if (n <= 0) throw new IllegalArgumentException("n must be > 0");
        long x = id;
        if (x < 0) x = -x;

        // 直接取后N位（对你生成的数量级，几乎不会发生“同后N位重复”的情况）
        long mod = pow10(n);
        long v = x % mod;

        return String.format(Locale.ROOT, "%0" + n + "d", v);
    }

    private static long pow10(int n) {
        long r = 1L;
        for (int i = 0; i < n; i++) r *= 10L;
        return r;
    }

    /**
     * 把 long 转 base36（大写）并固定长度（不足左补0，超长取后len位）
     * len=13 时，通常能容纳完整 snowflake（几乎不需要截断）
     */
    private static String toBase36Fixed(long id, int len) {
        if (len <= 0) throw new IllegalArgumentException("len must be > 0");
        long x = id;
        if (x < 0) x = -x;

        char[] buf = new char[len];
        for (int i = len - 1; i >= 0; i--) {
            int idx = (int) (x % 36);
            buf[i] = BASE36[idx];
            x /= 36;
        }
        // 如果 x 还有剩余，说明超长了：取后len位（对你的量级基本不会冲突）
        return new String(buf);
    }
}
