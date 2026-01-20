package io.geekidea.boot.util;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Snowflake 雪花算法ID生成器（64-bit）
 *
 * 结构（默认）：
 *  1bit   符号位（固定0）
 *  41bit  时间戳（毫秒）
 *  5bit   datacenterId（0~31）
 *  5bit   workerId（0~31）
 *  12bit  sequence（0~4095，同毫秒内自增）
 *
 * 特性：
 * - 单机高并发下每毫秒可生成 4096 个不重复ID
 * - 多机部署：通过配置 datacenterId + workerId 保证全局唯一
 *
 * 时钟回拨处理：
 * - 如果检测到系统时间回拨（current < lastTimestamp），默认“等待直到追上”
 * - 如果回拨过大，可改为抛异常/或启用容错策略（这里给出等待策略）
 */
public class SnowflakeIdWorker {

    /** 自定义起始时间戳（2020-01-01 00:00:00），减少时间戳占用，提高可读性 */
    private static final long TWEPOCH = 1577836800000L;

    private static final long WORKER_ID_BITS = 5L;
    private static final long DATACENTER_ID_BITS = 5L;
    private static final long SEQUENCE_BITS = 12L;

    private static final long MAX_WORKER_ID = ~(-1L << WORKER_ID_BITS);         // 31
    private static final long MAX_DATACENTER_ID = ~(-1L << DATACENTER_ID_BITS); // 31
    private static final long SEQUENCE_MASK = ~(-1L << SEQUENCE_BITS);          // 4095

    private static final long WORKER_ID_SHIFT = SEQUENCE_BITS;                           // 12
    private static final long DATACENTER_ID_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS;      // 17
    private static final long TIMESTAMP_LEFT_SHIFT = SEQUENCE_BITS + WORKER_ID_BITS + DATACENTER_ID_BITS; // 22

    private final long workerId;
    private final long datacenterId;

    /** 同一毫秒内的序列（0~4095） */
    private long sequence = 0L;
    /** 上一次生成ID的时间戳（毫秒） */
    private long lastTimestamp = -1L;

    public SnowflakeIdWorker(long datacenterId, long workerId) {
        if (workerId < 0 || workerId > MAX_WORKER_ID) {
            throw new IllegalArgumentException("workerId must be between 0 and " + MAX_WORKER_ID + ", but got: " + workerId);
        }
        if (datacenterId < 0 || datacenterId > MAX_DATACENTER_ID) {
            throw new IllegalArgumentException("datacenterId must be between 0 and " + MAX_DATACENTER_ID + ", but got: " + datacenterId);
        }
        this.workerId = workerId;
        this.datacenterId = datacenterId;
    }

    /**
     * 生成下一个全局唯一ID（线程安全）
     */
    public synchronized long nextId() {
        long timestamp = timeGen();

        // 1) 时钟回拨处理
        if (timestamp < lastTimestamp) {
            // 等待直到追平（简单可靠；如果你更希望快速失败，可以改成 throw）
            long offset = lastTimestamp - timestamp;
            timestamp = waitUntil(lastTimestamp, offset);
        }

        // 2) 同毫秒内：sequence 自增
        if (timestamp == lastTimestamp) {
            sequence = (sequence + 1) & SEQUENCE_MASK;
            // sequence 用完：等到下一毫秒
            if (sequence == 0) {
                timestamp = tilNextMillis(lastTimestamp);
            }
        } else {
            // 3) 不同毫秒：sequence 重置（可选随机起步，降低多机同配置风险）
            sequence = ThreadLocalRandom.current().nextInt(0, 2); // 0或1，避免极端情况下多个实例同毫秒同序列
        }

        lastTimestamp = timestamp;

        // 4) 拼接64-bit ID
        return ((timestamp - TWEPOCH) << TIMESTAMP_LEFT_SHIFT)
                | (datacenterId << DATACENTER_ID_SHIFT)
                | (workerId << WORKER_ID_SHIFT)
                | sequence;
    }

    /** 等待直到时间追平 lastTimestamp */
    private long waitUntil(long targetTimestamp, long offsetMs) {
        // 简单等待策略：最多等 offsetMs + 少许冗余
        long deadline = System.currentTimeMillis() + offsetMs + 5;
        long ts;
        do {
            ts = timeGen();
            if (ts >= targetTimestamp) return ts;
            // 让出CPU，避免死循环烧CPU
            Thread.yield();
        } while (System.currentTimeMillis() <= deadline);

        // 还没追平：继续强等到下一毫秒（保证不重复）
        return tilNextMillis(targetTimestamp);
    }

    /** 等到下一毫秒 */
    private long tilNextMillis(long lastTs) {
        long ts = timeGen();
        while (ts <= lastTs) {
            ts = timeGen();
        }
        return ts;
    }

    private long timeGen() {
        return System.currentTimeMillis();
    }
}
