package io.geekidea.boot;

import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.SimulatorChannelInitializer;
import io.geekidea.boot.jt8082.handler.SimulatorClientHandler;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.service.ContainerService;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.geekidea.boot.util.DeviceIdGenerator2;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 模拟器启动器（分批版：每批500个，批间隔约5秒）
 *
 * 流程：
 * 1) 生成设备 sessions
 * 2) 每批500：先写库 -> 再发起连接 -> 等待本批连接结果一段时间 -> 批间隔约5秒
 * 3) 进程永久运行，直到你主动停止
 */
@Component
@RequiredArgsConstructor
public class SimulatorRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorRunner.class);

    /** 固定批大小：500 */
    private static final int BATCH_SIZE = 500;

    /** 固定批间隔：5s 左右 */
    private static final long BATCH_INTERVAL_MS = 5000L;

    /** connect 超时（与 Bootstrap 里的 CONNECT_TIMEOUT_MILLIS 保持一致） */
    private static final int CONNECT_TIMEOUT_MILLIS = 8000;

    /** 每批等待连接结果的最大时间（避免下一批叠加太多“正在握手”的连接） */
    private static final long BATCH_AWAIT_MS = CONNECT_TIMEOUT_MILLIS + 2000L;

    private final SimulatorProperties props;
    private final DeviceDbSyncService dbSyncService;
    private final SimulatorChannelInitializer channelInitializer;
    private final ContainerService containerService;

    /** 用 latch 保持 JVM 不退出（不依赖 System.in） */
    private final CountDownLatch keepAliveLatch = new CountDownLatch(1);

    /** 保存 group，停止时优雅关闭 */
    private volatile EventLoopGroup group;

    @Override
    public void run(String... args) throws Exception {

        // 0) 基础校验
        if (props.getHost() == null || props.getHost().trim().isEmpty()) {
            throw new IllegalArgumentException("simulator.host 不能为空");
        }
        if (props.getPort() <= 0) {
            throw new IllegalArgumentException("simulator.port 必须 > 0");
        }
        if (props.getDeviceCount() <= 0) {
            throw new IllegalArgumentException("simulator.deviceCount 必须 > 0");
        }

        // 1) 生成设备（imei/sn/qrCode）
        List<DeviceSession> sessions = DeviceIdGenerator2.generateSessions(props.getDeviceCount());
        log.info("[SIM_GEN] deviceCount={} firstImei={}",
                sessions.size(), sessions.isEmpty() ? "null" : sessions.get(0).getImei());

        // 2) Netty 启动
        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() * 2));
        this.group = new NioEventLoopGroup(threads);

        Bootstrap bs = new Bootstrap();
        bs.group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, CONNECT_TIMEOUT_MILLIS)
                .handler(channelInitializer);

        InetSocketAddress remote = new InetSocketAddress(props.getHost(), props.getPort());

        // 3) 分批执行：每批500
        int total = sessions.size();
        int batchNo = 0;

        for (int start = 0; start < total; start += BATCH_SIZE) {
            long batchStartMs = System.currentTimeMillis();
            batchNo++;

            int end = Math.min(start + BATCH_SIZE, total);
            List<DeviceSession> batch = sessions.subList(start, end);

            String firstImei = batch.isEmpty() ? "null" : batch.get(0).getImei();
            String lastImei = batch.isEmpty() ? "null" : batch.get(batch.size() - 1).getImei();

            log.info("[SIM_BATCH_BEGIN] batchNo={} range=[{}..{}) size={} firstImei={} lastImei={}",
                    batchNo, start, end, batch.size(), firstImei, lastImei);

            // 3.1) 每批先写库（不再一次性写全量）
            try {
                dbSyncService.prepareBeforeConnect(batch);
                log.info("[SIM_BATCH_DB_OK] batchNo={} size={}", batchNo, batch.size());
            } catch (Exception e) {
                // 写库失败：本批直接跳过连接，避免大量“无记录连接”
                log.error("[SIM_BATCH_DB_FAIL] batchNo={} size={} err={}",
                        batchNo, batch.size(), e.getMessage(), e);

                // 仍然按批间隔走，避免疯狂重试
                sleepToNextBatch(batchStartMs, batchNo);
                continue;
            }

            // 3.2) 本批连接（不再一次性全量 connect）
            CountDownLatch batchLatch = new CountDownLatch(batch.size());

            for (DeviceSession session : batch) {
                final DeviceSession s = session;

                Bootstrap b = bs.clone().attr(SimulatorClientHandler.ATTR_SESSION, s);

                int finalBatchNo = batchNo;
                b.connect(remote).addListener((ChannelFutureListener) f -> {
                    try {
                        if (f.isSuccess()) {
                            Channel ch = f.channel();
                            log.info("[CONNECT_OK] batchNo={} imei={} ch={} local={} remote={}",
                                    finalBatchNo,
                                    s.getImei(),
                                    ch.id().asShortText(),
                                    ch.localAddress(),
                                    ch.remoteAddress());
                        } else {
                            dbSyncService.markConnectFail(s, props.getHost(), props.getPort(), f.cause());
                        }
                    } finally {
                        batchLatch.countDown();
                    }
                });

                // （可选）批内小节流：如果你 props 里配置了 connectIntervalMs，就每个连接之间睡一下
                // 不配就是 0，不影响你“每批500，批间隔5s”的大节奏
                if (props.getConnectIntervalMs() > 0) {
                    try {
                        Thread.sleep(props.getConnectIntervalMs());
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            // 3.3) 等待本批连接结果一段时间（成功/失败都会 countDown），避免下一批叠加太多“正在握手”的连接
            try {
                boolean done = batchLatch.await(BATCH_AWAIT_MS, TimeUnit.MILLISECONDS);
                log.info("[SIM_BATCH_CONNECT_WAIT] batchNo={} done={} awaitMs={}",
                        batchNo, done, BATCH_AWAIT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[SIM_BATCH_CONNECT_WAIT_INTERRUPTED] batchNo={}", batchNo);
            }

            // 3.4) 批间隔：约 5 秒（不足补齐）
            sleepToNextBatch(batchStartMs, batchNo);

            log.info("[SIM_BATCH_END] batchNo={} range=[{}..{}) size={}", batchNo, start, end, batch.size());
        }

        // 4) shutdownHook：你点 IDEA Stop / kill 进程，会触发这里优雅关闭
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                log.warn("[SIM_SHUTDOWN_HOOK] stopping...");
                stopNetty();
            } finally {
                keepAliveLatch.countDown();
            }
        }, "simulator-shutdown-hook"));

        // 5) 保持程序一直运行
        log.info("[SIM_READY] totalDevices={} batchSize={} batchIntervalMs={} (connect tasks submitted). keep running...",
                props.getDeviceCount(), BATCH_SIZE, BATCH_INTERVAL_MS);

        try {
            keepAliveLatch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 批间隔控制：让每批“开始时间”到“下一批开始时间”尽量接近 5s
     */
    private void sleepToNextBatch(long batchStartMs, int batchNo) {
        long elapsed = System.currentTimeMillis() - batchStartMs;
        long sleepMs = BATCH_INTERVAL_MS - elapsed;

        if (sleepMs > 0) {
            try {
                log.info("[SIM_BATCH_SLEEP] batchNo={} elapsedMs={} sleepMs={}", batchNo, elapsed, sleepMs);
                Thread.sleep(sleepMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[SIM_BATCH_SLEEP_INTERRUPTED] batchNo={}", batchNo);
            }
        } else {
            // 本批自身耗时已超过 5s，就不额外睡了
            log.info("[SIM_BATCH_SLEEP_SKIP] batchNo={} elapsedMs={} (>= {})", batchNo, elapsed, BATCH_INTERVAL_MS);
        }
    }

    @PreDestroy
    public void onDestroy() {
        try {
            log.warn("[SIM_PREDESTROY] spring context closing, stopping...");
            stopNetty();
        } finally {
            keepAliveLatch.countDown();
        }
    }

    /** 优雅关闭 Netty group */
    private void stopNetty() {
        EventLoopGroup g = this.group;
        if (g == null) return;

        try {
            g.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
            log.warn("[SIM_STOP] eventLoopGroup shutdown done.");
        } catch (Exception e) {
            log.error("[SIM_STOP_ERR] {}", e.getMessage(), e);
        }
    }
}
