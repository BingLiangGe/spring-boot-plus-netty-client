//package io.geekidea.boot;
//
//import io.geekidea.boot.jt8082.DeviceSession;
//import io.geekidea.boot.jt8082.SimulatorChannelInitializer;
//import io.geekidea.boot.jt8082.handler.SimulatorClientHandler;
//import io.geekidea.boot.jt8082.config.SimulatorProperties;
//import io.geekidea.boot.jt8082.service.ContainerService;
//import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
//import io.geekidea.boot.util.DeviceIdGenerator2;
//import io.netty.bootstrap.Bootstrap;
//import io.netty.channel.*;
//import io.netty.channel.nio.NioEventLoopGroup;
//import io.netty.channel.socket.nio.NioSocketChannel;
//import lombok.RequiredArgsConstructor;
//import org.slf4j.Logger;
//import org.slf4j.LoggerFactory;
//import org.springframework.boot.CommandLineRunner;
//import org.springframework.stereotype.Component;
//
//import javax.annotation.PreDestroy;
//import java.net.InetSocketAddress;
//import java.util.List;
//import java.util.concurrent.CountDownLatch;
//import java.util.concurrent.Semaphore;
//import java.util.concurrent.TimeUnit;
//
///**
// * 模拟器启动器（分批 + 批内并发上限版）
// *
// * 目标：避免瞬间并发 connect 把服务端 listen/backlog/SYN 队列冲爆，导致 ConnectTimeout / SYN cookies / SYN drop。
// *
// * 特性：
// * - 每批 500：先写库 -> 再 connect
// * - 批间隔：约 5 秒
// * - 批内并发：最多 100 个“正在握手/等待connect结果”的连接（Semaphore 控制）
// * - 每批等待 connect 结果一段时间，避免下一批叠加过多半连接/握手中的连接
// * - JVM 常驻运行，直到你主动停止
// */
//@Component
//@RequiredArgsConstructor
//public class SimulatorRunner2 implements CommandLineRunner {
//
//    private static final Logger log = LoggerFactory.getLogger(SimulatorRunner2.class);
//
//    /** 固定批大小：500 */
//    private static final int BATCH_SIZE = 500;
//
//    /** 固定批间隔：5s 左右 */
//    private static final long BATCH_INTERVAL_MS = 5000L;
//
//    /** connect 超时（与 Bootstrap 里的 CONNECT_TIMEOUT_MILLIS 保持一致） */
//    private static final int CONNECT_TIMEOUT_MILLIS = 8000;
//
//    /**
//     * 每批等待连接结果的最大时间
//     * 注意：批内有并发上限，500 个可能需要多轮才能全部发起完成
//     * 这里给稍微宽一点：connect 超时 + 额外缓冲
//     */
//    private static final long BATCH_AWAIT_MS = CONNECT_TIMEOUT_MILLIS + 5000L;
//
//    /** 批内最大并发 connect 数（你要的：100） */
//    private static final int MAX_IN_FLIGHT_CONNECTS = 100;
//
//    /**
//     * 获取 permit 的最大等待时间（防止在极端情况下永久卡住）
//     * 如果你希望“宁愿一直等也不失败”，可以把它设很大，或直接用 acquire() 不设超时。
//     */
//    private static final long PERMIT_ACQUIRE_TIMEOUT_MS = 30000L;
//
//    private final SimulatorProperties props;
//    private final DeviceDbSyncService dbSyncService;
//    private final SimulatorChannelInitializer channelInitializer;
//    private final ContainerService containerService;
//
//    /** 保持 JVM 不退出 */
//    private final CountDownLatch keepAliveLatch = new CountDownLatch(1);
//
//    /** Netty group */
//    private volatile EventLoopGroup group;
//
//    @Override
//    public void run(String... args) throws Exception {
//
//        // 0) 基础校验
//        if (props.getHost() == null || props.getHost().trim().isEmpty()) {
//            throw new IllegalArgumentException("simulator.host 不能为空");
//        }
//        if (props.getPort() <= 0) {
//            throw new IllegalArgumentException("simulator.port 必须 > 0");
//        }
//        if (props.getDeviceCount() <= 0) {
//            throw new IllegalArgumentException("simulator.deviceCount 必须 > 0");
//        }
//
//        // 1) 生成设备（imei/sn/qrCode）
//        List<DeviceSession> sessions = DeviceIdGenerator2.generateSessions(props.getDeviceCount());
//        log.info("[SIM_GEN] deviceCount={} firstImei={}",
//                sessions.size(), sessions.isEmpty() ? "null" : sessions.get(0).getImei());
//
//        // 2) Netty 启动
//        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() * 2));
//        this.group = new NioEventLoopGroup(threads);
//
//        Bootstrap base = new Bootstrap();
//        base.group(group)
//                .channel(NioSocketChannel.class)
//                .option(ChannelOption.TCP_NODELAY, true)
//                .option(ChannelOption.SO_KEEPALIVE, true)
//                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MILLIS)
//                .handler(channelInitializer);
//
//        InetSocketAddress remote = new InetSocketAddress(props.getHost(), props.getPort());
//
//        // 3) 分批执行：每批 500
//        int total = sessions.size();
//        int batchNo = 0;
//
//        for (int start = 0; start < total; start += BATCH_SIZE) {
//            long batchStartMs = System.currentTimeMillis();
//            batchNo++;
//
//            int end = Math.min(start + BATCH_SIZE, total);
//            List<DeviceSession> batch = sessions.subList(start, end);
//
//            String firstImei = batch.isEmpty() ? "null" : batch.get(0).getImei();
//            String lastImei = batch.isEmpty() ? "null" : batch.get(batch.size() - 1).getImei();
//
//            log.info("[SIM_BATCH_BEGIN] batchNo={} range=[{}..{}) size={} firstImei={} lastImei={} maxInFlight={}",
//                    batchNo, start, end, batch.size(), firstImei, lastImei, MAX_IN_FLIGHT_CONNECTS);
//
//            // 3.1) 每批先写库
//            try {
//                dbSyncService.prepareBeforeConnect(batch);
//                log.info("[SIM_BATCH_DB_OK] batchNo={} size={}", batchNo, batch.size());
//            } catch (Exception e) {
//                log.error("[SIM_BATCH_DB_FAIL] batchNo={} size={} err={}",
//                        batchNo, batch.size(), e.getMessage(), e);
//
//                // 写库失败：本批跳过 connect，按节奏进入下一批
//                sleepToNextBatch(batchStartMs, batchNo);
//                continue;
//            }
//
//            // 3.2) 批内并发上限：Semaphore 控制“正在握手/等待 connect 结果”的连接数
//            final Semaphore connectSemaphore = new Semaphore(MAX_IN_FLIGHT_CONNECTS);
//
//            // 本批完成计数：无论成功失败都会 countDown
//            final CountDownLatch batchLatch = new CountDownLatch(batch.size());
//
//            for (DeviceSession session : batch) {
//                final DeviceSession s = session;
//
//                // 3.2.1 获取 permit：只有拿到 permit 才允许发起 connect
//                boolean acquired = false;
//                try {
//                    acquired = connectSemaphore.tryAcquire(PERMIT_ACQUIRE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
//                } catch (InterruptedException ie) {
//                    Thread.currentThread().interrupt();
//                    log.warn("[CONNECT_PERMIT_INTERRUPTED] batchNo={} imei={}", batchNo, s.getImei());
//                    // 中断后：本批剩余的就别继续了
//                    break;
//                }
//
//                if (!acquired) {
//                    // 超时没拿到 permit：说明前面握手中的连接太多/太慢
//                    // 这里选择：标记失败 + 继续下一台（也可以选择 break）
//                    Exception cause = new RuntimeException("Acquire connect permit timeout: " + PERMIT_ACQUIRE_TIMEOUT_MS + "ms");
//                    dbSyncService.markConnectFail(s, props.getHost(), props.getPort(), cause);
//                    batchLatch.countDown();
//                    log.warn("[CONNECT_PERMIT_TIMEOUT] batchNo={} imei={} permitWaitMs={}",
//                            batchNo, s.getImei(), PERMIT_ACQUIRE_TIMEOUT_MS);
//                    continue;
//                }
//
//                // 3.2.2 发起 connect（握手完成后一定要释放 permit）
//                Bootstrap b = base.clone().attr(SimulatorClientHandler.ATTR_SESSION, s);
//
//                int finalBatchNo = batchNo;
//                b.connect(remote).addListener((ChannelFutureListener) f -> {
//                    try {
//                        if (f.isSuccess()) {
//                            Channel ch = f.channel();
//                            log.info("[CONNECT_OK] batchNo={} imei={} ch={} local={} remote={}",
//                                    finalBatchNo,
//                                    s.getImei(),
//                                    ch.id().asShortText(),
//                                    ch.localAddress(),
//                                    ch.remoteAddress());
//                        } else {
//                            dbSyncService.markConnectFail(s, props.getHost(), props.getPort(), f.cause());
//                        }
//                    } finally {
//                        // 无论成功失败，都必须释放 permit + countDown
//                        connectSemaphore.release();
//                        batchLatch.countDown();
//                    }
//                });
//
//                // 3.2.3（可选）批内“微节流”：如果你 props 配置了 connectIntervalMs，就每个连接之间 sleep
//                if (props.getConnectIntervalMs() > 0) {
//                    try {
//                        Thread.sleep(props.getConnectIntervalMs());
//                    } catch (InterruptedException ie) {
//                        Thread.currentThread().interrupt();
//                        log.warn("[CONNECT_INTERVAL_INTERRUPTED] batchNo={} imei={}", batchNo, s.getImei());
//                        break;
//                    }
//                }
//            }
//
//            // 3.3 等待本批连接结果（到时不等了也会进下一批）
//            try {
//                boolean done = batchLatch.await(BATCH_AWAIT_MS, TimeUnit.MILLISECONDS);
//                int inFlight = MAX_IN_FLIGHT_CONNECTS - connectSemaphore.availablePermits();
//                log.info("[SIM_BATCH_CONNECT_WAIT] batchNo={} done={} awaitMs={} inFlightAfterWait={}",
//                        batchNo, done, BATCH_AWAIT_MS, inFlight);
//            } catch (InterruptedException e) {
//                Thread.currentThread().interrupt();
//                log.warn("[SIM_BATCH_CONNECT_WAIT_INTERRUPTED] batchNo={}", batchNo);
//            }
//
//            // 3.4 批间隔：约 5 秒（不足补齐）
//            sleepToNextBatch(batchStartMs, batchNo);
//
//            log.info("[SIM_BATCH_END] batchNo={} range=[{}..{}) size={}", batchNo, start, end, batch.size());
//        }
//
//        // 4) JVM stop hook
//        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
//            try {
//                log.warn("[SIM_SHUTDOWN_HOOK] stopping...");
//                stopNetty();
//            } finally {
//                keepAliveLatch.countDown();
//            }
//        }, "simulator-shutdown-hook"));
//
//        // 5) 保持程序一直运行
//        log.info("[SIM_READY] totalDevices={} batchSize={} batchIntervalMs={} maxInFlightConnects={} connectTimeoutMs={}. keep running...",
//                props.getDeviceCount(), BATCH_SIZE, BATCH_INTERVAL_MS, MAX_IN_FLIGHT_CONNECTS, CONNECT_TIMEOUT_MILLIS);
//
//        try {
//            keepAliveLatch.await();
//        } catch (InterruptedException e) {
//            Thread.currentThread().interrupt();
//        }
//    }
//
//    /**
//     * 批间隔控制：让每批“开始时间”到“下一批开始时间”尽量接近 5s
//     */
//    private void sleepToNextBatch(long batchStartMs, int batchNo) {
//        long elapsed = System.currentTimeMillis() - batchStartMs;
//        long sleepMs = BATCH_INTERVAL_MS - elapsed;
//
//        if (sleepMs > 0) {
//            try {
//                log.info("[SIM_BATCH_SLEEP] batchNo={} elapsedMs={} sleepMs={}", batchNo, elapsed, sleepMs);
//                Thread.sleep(sleepMs);
//            } catch (InterruptedException e) {
//                Thread.currentThread().interrupt();
//                log.warn("[SIM_BATCH_SLEEP_INTERRUPTED] batchNo={}", batchNo);
//            }
//        } else {
//            log.info("[SIM_BATCH_SLEEP_SKIP] batchNo={} elapsedMs={} (>= {})", batchNo, elapsed, BATCH_INTERVAL_MS);
//        }
//    }
//
//    @PreDestroy
//    public void onDestroy() {
//        try {
//            log.warn("[SIM_PREDESTROY] spring context closing, stopping...");
//            stopNetty();
//        } finally {
//            keepAliveLatch.countDown();
//        }
//    }
//
//    /** 优雅关闭 Netty group */
//    private void stopNetty() {
//        EventLoopGroup g = this.group;
//        if (g == null) return;
//
//        try {
//            g.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
//            log.warn("[SIM_STOP] eventLoopGroup shutdown done.");
//        } catch (Exception e) {
//            log.error("[SIM_STOP_ERR] {}", e.getMessage(), e);
//        }
//    }
//}
