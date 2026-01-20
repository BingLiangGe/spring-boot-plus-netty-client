package io.geekidea.boot;

import io.geekidea.boot.jt8082.DeviceIdGenerator;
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
 * 模拟器启动器（稳定版：不会自己挂）
 * 1) 生成设备
 * 2) 连接前写库
 * 3) Netty connect
 * 4) 进程永久运行，直到你主动停止
 */
@Component
@RequiredArgsConstructor
public class SimulatorRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorRunner.class);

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

        // 0) 基础校验（防止空 host/port）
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

        // 2) 连接前写库（关键）
        dbSyncService.prepareBeforeConnect(sessions);

        // 3) Netty 启动
        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() * 2));
        this.group = new NioEventLoopGroup(threads);

        Bootstrap bs = new Bootstrap();
        bs.group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 8000)
                .handler(channelInitializer);

        // 4) 逐个设备连接（节流）
        InetSocketAddress remote = new InetSocketAddress(props.getHost(), props.getPort());
        for (DeviceSession session : sessions) {

            Bootstrap b = bs.clone().attr(SimulatorClientHandler.ATTR_SESSION, session);

            b.connect(remote).addListener((ChannelFutureListener) f -> {
                if (f.isSuccess()) {
                    Channel ch = f.channel();
                    log.info("[CONNECT_OK] imei={} ch={} local={} remote={}",
                            session.getImei(),
                            ch.id().asShortText(),
                            ch.localAddress(),
                            ch.remoteAddress());
                } else {
                    dbSyncService.markConnectFail(session, props.getHost(), props.getPort(), f.cause());
                }
            });

            if (props.getConnectIntervalMs() > 0) {
                Thread.sleep(props.getConnectIntervalMs());
            }
        }

        // 5) 注册 JVM shutdownHook：你点 IDEA Stop / kill 进程，会触发这里优雅关闭
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                log.warn("[SIM_SHUTDOWN_HOOK] stopping...");
                stopNetty();
            } finally {
                keepAliveLatch.countDown();
            }
        }, "simulator-shutdown-hook"));

        // 6) 关键：保持程序一直运行（不依赖 System.in）
        log.info("[SIM_READY] startedDevices={} (connect tasks submitted). keep running...",
                props.getDeviceCount());

        try {
            keepAliveLatch.await(); // 一直等到 shutdownHook 或 @PreDestroy countDown
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @PreDestroy
    public void onDestroy() {
        // Spring 容器关闭时会调用（比如你正常停止应用）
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
            // 给点时间让 close/flush 完成
            g.shutdownGracefully(0, 5, TimeUnit.SECONDS).syncUninterruptibly();
            log.warn("[SIM_STOP] eventLoopGroup shutdown done.");
        } catch (Exception e) {
            log.error("[SIM_STOP_ERR] {}", e.getMessage(), e);
        }
    }
}
