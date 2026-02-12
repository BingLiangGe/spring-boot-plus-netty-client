package io.geekidea.boot;

import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.SimulatorChannelInitializer;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.handler.SimulatorClientHandler;
import io.geekidea.boot.jt8082.service.ContainerService;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.geekidea.boot.util.DeviceIdGenerator2;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.PooledByteBufAllocator;
import io.netty.channel.*;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.concurrent.GlobalEventExecutor;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;

/**
 * 稳定上万连接的关键点：
 * 1) 每批连接：仍保留（避免一次性全量）
 * 2) 批内：增加 maxInFlightConnects（握手并发上限）
 * 3) 可选：connectRatePerSecond（连接速率上限）
 * 4) 统计与兜底：任何异常都只记日志，不让 JVM 直接崩
 */
@Component
@RequiredArgsConstructor
public class SimulatorRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorRunner.class);

    private final SimulatorProperties props;
    private final DeviceDbSyncService dbSyncService;
    private final SimulatorChannelInitializer channelInitializer;
    private final ContainerService containerService;

    private final CountDownLatch keepAliveLatch = new CountDownLatch(1);
    private volatile EventLoopGroup group;

    // 连接统计
    private final LongAdder connectOk = new LongAdder();
    private final LongAdder connectFail = new LongAdder();

    // 活跃连接收集（便于你观察“当前在线连接数”）
    private final ChannelGroup channels = new DefaultChannelGroup("sim-channels", GlobalEventExecutor.INSTANCE);

    @Override
    public void run(String... args) throws Exception {

        Thread.setDefaultUncaughtExceptionHandler((t, e) ->
                log.error("[SIM_UNCAUGHT] thread={} err={}", t.getName(), e.getMessage(), e)
        );

        // 基础校验
        if (props.getHost() == null || props.getHost().trim().isEmpty()) {
            throw new IllegalArgumentException("simulator.host 不能为空");
        }
        if (props.getPort() <= 0) {
            throw new IllegalArgumentException("simulator.port 必须 > 0");
        }
        if (props.getDeviceCount() <= 0) {
            throw new IllegalArgumentException("simulator.deviceCount 必须 > 0");
        }

        // 生成设备
        List<DeviceSession> sessions = DeviceIdGenerator2.generateSessions(props.getDeviceCount());
        log.info("[SIM_GEN] deviceCount={} firstImei={}",
                sessions.size(), sessions.isEmpty() ? "null" : sessions.get(0).getImei());

        // Netty group
        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() * 2));
        this.group = new NioEventLoopGroup(threads);

        Bootstrap bs = new Bootstrap();
        bs.group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, props.getConnectTimeoutMillis())
                //连接数上去后强烈建议用池化分配器，减少 DirectMemory 抖动
                .option(ChannelOption.ALLOCATOR, PooledByteBufAllocator.DEFAULT)
                .handler(channelInitializer);

        InetSocketAddress remote = new InetSocketAddress(props.getHost(), props.getPort());

        //核心：限制“正在握手的连接数”
        final int maxInFlight = Math.max(1, props.getMaxInFlightConnects());
        final Semaphore inFlightSemaphore = new Semaphore(maxInFlight);

        // 可选：连接速率限制
        final int rate = props.getConnectRatePerSecond();
        final long intervalNs = rate > 0 ? (1_000_000_000L / Math.max(1, rate)) : 0L;
        long nextNs = System.nanoTime();

        // 统计打印（每 5 秒）
        startStatsReporter(inFlightSemaphore);

        int total = sessions.size();
        int batchNo = 0;

        for (int start = 0; start < total; start += props.getBatchSize()) {
            long batchStartMs = System.currentTimeMillis();
            batchNo++;

            int end = Math.min(start + props.getBatchSize(), total);
            List<DeviceSession> batch = sessions.subList(start, end);

            log.info("[SIM_BATCH_BEGIN] batchNo={} range=[{}..{}) size={}", batchNo, start, end, batch.size());

            // 1) 每批先写库（Runner 线程，不在 Netty I/O 线程）
            try {
                dbSyncService.prepareBeforeConnect(batch);
                log.info("[SIM_BATCH_DB_OK] batchNo={} size={}", batchNo, batch.size());
            } catch (Exception e) {
                log.error("[SIM_BATCH_DB_FAIL] batchNo={} size={} err={}", batchNo, batch.size(), e.getMessage(), e);
                sleepToNextBatch(batchStartMs, batchNo);
                continue;
            }

            // 2) 批内连接
            CountDownLatch batchLatch = new CountDownLatch(batch.size());

            for (DeviceSession s : batch) {

                // 2.1 速率限制：每秒最多 rate 个 connect（可选）
                if (intervalNs > 0) {
                    long now = System.nanoTime();
                    if (now < nextNs) {
                        LockSupport.parkNanos(nextNs - now);
                    }
                    nextNs = Math.max(nextNs + intervalNs, System.nanoTime());
                }

                // 2.2 in-flight 限制：同时最多 maxInFlight 个 connect 在握手
                inFlightSemaphore.acquireUninterruptibly();

                Bootstrap b = bs.clone().attr(SimulatorClientHandler.ATTR_SESSION, s);

                int finalBatchNo = batchNo;
                b.connect(remote).addListener((ChannelFutureListener) f -> {
                    try {
                        if (f.isSuccess()) {
                            Channel ch = f.channel();
                            channels.add(ch);
                            connectOk.increment();
                            //大量连接时不建议每条都 INFO
                            log.debug("[CONNECT_OK] batchNo={} imei={} ch={}", finalBatchNo, s.getImei(), ch.id().asShortText());
                        } else {
                            connectFail.increment();
                            dbSyncService.markConnectFail(s, props.getHost(), props.getPort(), f.cause());
                        }
                    } catch (Exception ex) {
                        connectFail.increment();
                        log.error("[CONNECT_CB_ERR] imei={} err={}", s.getImei(), ex.getMessage(), ex);
                    } finally {
                        inFlightSemaphore.release();
                        batchLatch.countDown();
                    }
                });

                // 2.3 批内额外 sleep（可选）
                if (props.getConnectIntervalMs() > 0) {
                    try {
                        Thread.sleep(props.getConnectIntervalMs());
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }

            // 3) 等待本批连接结果（避免下一批叠加过多握手）
            try {
                boolean done = batchLatch.await(props.getBatchAwaitMs(), TimeUnit.MILLISECONDS);
                log.info("[SIM_BATCH_CONNECT_WAIT] batchNo={} done={} awaitMs={}", batchNo, done, props.getBatchAwaitMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[SIM_BATCH_CONNECT_WAIT_INTERRUPTED] batchNo={}", batchNo);
            }

            // 4) 批间隔
            sleepToNextBatch(batchStartMs, batchNo);
            log.info("[SIM_BATCH_END] batchNo={} range=[{}..{}) size={}", batchNo, start, end, batch.size());
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                log.warn("[SIM_SHUTDOWN_HOOK] stopping...");
                stopNetty();
            } finally {
                keepAliveLatch.countDown();
            }
        }, "simulator-shutdown-hook"));

        log.info("[SIM_READY] totalDevices={} batchSize={} batchIntervalMs={} maxInFlightConnects={} rate={}",
                props.getDeviceCount(), props.getBatchSize(), props.getBatchIntervalMs(), props.getMaxInFlightConnects(), props.getConnectRatePerSecond());

        keepAliveLatch.await();
    }

    private void startStatsReporter(Semaphore inFlightSemaphore) {
        EventLoopGroup g = this.group;
        if (g == null) return;

        g.next().scheduleAtFixedRate(() -> {
            try {
                long ok = connectOk.sum();
                long fail = connectFail.sum();
                int inFlight = props.getMaxInFlightConnects() - inFlightSemaphore.availablePermits();
                int active = channels.size();

                log.info("[SIM_STATS] ok={} fail={} activeChannels={} inFlightConnects={}/{}",
                        ok, fail, active, inFlight, props.getMaxInFlightConnects());
            } catch (Exception e) {
                log.warn("[SIM_STATS_ERR] {}", e.getMessage(), e);
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    private void sleepToNextBatch(long batchStartMs, int batchNo) {
        long elapsed = System.currentTimeMillis() - batchStartMs;
        long sleepMs = props.getBatchIntervalMs() - elapsed;

        if (sleepMs > 0) {
            try {
                log.info("[SIM_BATCH_SLEEP] batchNo={} elapsedMs={} sleepMs={}", batchNo, elapsed, sleepMs);
                Thread.sleep(sleepMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.warn("[SIM_BATCH_SLEEP_INTERRUPTED] batchNo={}", batchNo);
            }
        } else {
            log.info("[SIM_BATCH_SLEEP_SKIP] batchNo={} elapsedMs={} (>= {})", batchNo, elapsed, props.getBatchIntervalMs());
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
