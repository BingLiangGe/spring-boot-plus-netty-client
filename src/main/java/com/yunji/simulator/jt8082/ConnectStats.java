package com.yunji.simulator.jt8082;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 连接统计：成功/失败/当前在线
 * 用 Atomic* 保证并发安全
 */
public class ConnectStats {

    /** 发起连接次数 */
    private final AtomicInteger totalAttempt = new AtomicInteger(0);
    /** 连接成功次数 */
    private final AtomicInteger totalSuccess = new AtomicInteger(0);
    /** 连接失败次数 */
    private final AtomicInteger totalFail = new AtomicInteger(0);

    /** 当前在线数（channelActive +1，channelInactive -1） */
    private final AtomicInteger online = new AtomicInteger(0);

    /** 最近一次打印时间（限频） */
    private final AtomicLong lastPrintMs = new AtomicLong(0);

    public void incAttempt() {
        totalAttempt.incrementAndGet();
    }

    public void incSuccess() {
        totalSuccess.incrementAndGet();
    }

    public void incFail() {
        totalFail.incrementAndGet();
    }

    public void incOnline() {
        online.incrementAndGet();
    }

    public void decOnline() {
        online.decrementAndGet();
    }

    public int getTotalAttempt() {
        return totalAttempt.get();
    }

    public int getTotalSuccess() {
        return totalSuccess.get();
    }

    public int getTotalFail() {
        return totalFail.get();
    }

    public int getOnline() {
        return online.get();
    }

    /**
     * 限频打印（避免 1000 台刷屏）
     */
    public boolean shouldPrint(long intervalMs) {
        long now = System.currentTimeMillis();
        long last = lastPrintMs.get();
        if (now - last >= intervalMs) {
            return lastPrintMs.compareAndSet(last, now);
        }
        return false;
    }
}
