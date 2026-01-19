package io.geekidea.boot;


import io.geekidea.boot.jt8082.DeviceIdGenerator;
import io.geekidea.boot.jt8082.DeviceSession;
import io.geekidea.boot.jt8082.SimulatorChannelInitializer;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.handler.SimulatorClientHandler;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.net.InetSocketAddress;
import java.util.List;

/**
 * Spring Boot 启动后自动执行：
 * 1) 生成设备
 * 2) 连接前写库（t_container / tl_device_bind_record）
 * 3) Netty 批量 connect
 */
@Component
@RequiredArgsConstructor
public class SimulatorRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(SimulatorRunner.class);

    private final SimulatorProperties props;
    private final DeviceDbSyncService dbSyncService;
    private final SimulatorChannelInitializer channelInitializer;

    @Override
    public void run(String... args) throws Exception {

        // 1) 生成设备（imei/sn/qrCode）
        List<DeviceSession> sessions = DeviceIdGenerator.generateSessions(props.getDeviceCount());
        log.info("[SIM_GEN] deviceCount={} firstImei={}", sessions.size(), sessions.isEmpty() ? "null" : sessions.get(0).getImei());

        // 2) 连接前写库（关键）
        dbSyncService.prepareBeforeConnect(sessions);

        // 3) Netty 启动
        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() * 2));
        EventLoopGroup group = new NioEventLoopGroup(threads);

        Bootstrap bs = new Bootstrap();
        bs.group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 8000)
                .handler(channelInitializer);

        // 4) 逐个设备连接（节流）
        for (DeviceSession session : sessions) {

            Bootstrap b = bs.clone().attr(SimulatorClientHandler.ATTR_SESSION, session);

            b.connect(new InetSocketAddress(props.getHost(), props.getPort()))
                    .addListener((ChannelFutureListener) f -> {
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

        log.info("[SIM_READY] startedDevices={} (connect tasks submitted). press ENTER to stop...", props.getDeviceCount());
        System.in.read();

        log.info("[SIM_STOP] shutting down eventLoopGroup...");
        group.shutdownGracefully();
        log.info("[SIM_STOP] done.");
    }
}
