package com.yunji.simulator.jt808;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class Jt808SimulatorMain {

    private static final String HOST = "117.21.14.222";
    private static final int PORT = 62522;

    private static final int CLIENTS = 1000;

    /** 每批启动多少个连接 */
    private static final int BATCH_SIZE = 50;

    /** 两批之间间隔（ms），避免瞬时冲击 */
    private static final int BATCH_INTERVAL_MS = 200;

    /** 心跳周期（秒） */
    private static final int HEARTBEAT_SECONDS = 50;

    public static void main(String[] args) throws Exception {

        // 1) 生成 1000 个 imei
        List<String> imeis = DeviceIdGenerator.generateImeis(CLIENTS);

        // 2) Netty
        EventLoopGroup group = new NioEventLoopGroup(); // Windows 下足够用
        try {
            SimulatorHandler handler = new SimulatorHandler(HEARTBEAT_SECONDS);

            Bootstrap bootstrap = new Bootstrap()
                    .group(group)
                    .channel(NioSocketChannel.class)
                    .option(ChannelOption.TCP_NODELAY, true)
                    .option(ChannelOption.SO_KEEPALIVE, true)
                    .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 8000)
                    .handler(new SimulatorClientInitializer(handler));

            // 3) 分批连接
            connectInBatches(group, bootstrap, imeis);

            // 4) 不退出
            System.out.println("[SIM] started " + CLIENTS + " clients, press Ctrl+C to stop.");
            Thread.currentThread().join();

        } finally {
            group.shutdownGracefully();
        }
    }

    private static void connectInBatches(EventLoopGroup group, Bootstrap bootstrap, List<String> imeis) {
        int total = imeis.size();
        int batches = (total + BATCH_SIZE - 1) / BATCH_SIZE;

        for (int b = 0; b < batches; b++) {
            final int batchIndex = b;
            group.schedule(() -> {
                int start = batchIndex * BATCH_SIZE;
                int end = Math.min(start + BATCH_SIZE, total);

                for (int i = start; i < end; i++) {
                    String imei = imeis.get(i);
                    DeviceSession session = new DeviceSession(imei);

                    bootstrap.connect(new InetSocketAddress(HOST, PORT))
                            .addListener((ChannelFutureListener) future -> {
                                if (future.isSuccess()) {
                                    Channel ch = future.channel();

                                    // 绑定 session
                                    ch.attr(SimulatorHandler.ATTR_SESSION).set(session);

                                    // 可选：监听断开重连（你后面要更“真实”，可以加指数退避）
                                    ch.closeFuture().addListener(cf -> {
                                        // 这里先不自动重连（1000个重连会更复杂）
                                        // 你需要我可以给你“断线指数退避重连 + 保持 imei 不变”的版本
                                    });

                                } else {
                                    System.out.println("[SIM-CONNECT-FAIL] imei=" + imei
                                            + " cause=" + future.cause().getMessage());
                                }
                            });
                }

                System.out.println("[SIM] batch " + (batchIndex + 1) + "/" + batches
                        + " started, range=[" + start + "," + end + ")");

            }, (long) b * BATCH_INTERVAL_MS, TimeUnit.MILLISECONDS);
        }
    }
}
