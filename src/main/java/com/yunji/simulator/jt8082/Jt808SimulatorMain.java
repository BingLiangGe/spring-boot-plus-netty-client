package com.yunji.simulator.jt8082;

import com.yunji.simulator.jt8082.codec.Jt808ClientDecoder;
import com.yunji.simulator.jt8082.codec.Jt808ClientEncoder;
import com.yunji.simulator.jt8082.handler.SimulatorClientHandler;
import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.codec.DelimiterBasedFrameDecoder;
import io.netty.handler.timeout.IdleStateHandler;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Windows 上模拟 1000 台 JT808 设备（纯客户端）
 */
public class Jt808SimulatorMain {

    public static void main(String[] args) throws Exception {

        SimulatorConfig cfg = new SimulatorConfig();
        cfg.host = "117.21.14.222";
        cfg.port = 62522;
        cfg.deviceCount = 1000;
        cfg.connectIntervalMs = 5;
        cfg.heartbeatSeconds = 30;

        List<String> imeis = DeviceIdGenerator.generateImeis(cfg.deviceCount);

        int threads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors() * 2));
        EventLoopGroup group = new NioEventLoopGroup(threads);

        Bootstrap bs = new Bootstrap();
        bs.group(group)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)
                .option(ChannelOption.SO_KEEPALIVE, true)
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 8000)
                .handler(new ChannelInitializer<Channel>() {
                    @Override
                    protected void initChannel(Channel ch) {
                        ChannelPipeline p = ch.pipeline();

                        // 心跳：writer idle
                        p.addLast("idle", new IdleStateHandler(0, cfg.heartbeatSeconds, 0, TimeUnit.SECONDS));

                        // 按 0x7e 切帧（和你服务端一致）
                        p.addLast("frame",
                                new DelimiterBasedFrameDecoder(
                                        1100,
                                        Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER}),
                                        Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER, JT808Const.PKG_DELIMITER})
                                ));

                        // JT808 解码/编码
                        p.addLast("decoder", new Jt808ClientDecoder());
                        p.addLast("encoder", new Jt808ClientEncoder());

                        // 业务逻辑
                        p.addLast("handler", new SimulatorClientHandler());
                    }
                });

        // 逐个设备连接（节流）
        for (int i = 0; i < imeis.size(); i++) {
            String imei = imeis.get(i);
            DeviceSession session = new DeviceSession(imei);

            // Bootstrap.attr：给每个 channel 绑定 session
            Bootstrap b = bs.clone().attr(SimulatorClientHandler.ATTR_SESSION, session);

            b.connect(new InetSocketAddress(cfg.host, cfg.port))
                    .addListener((ChannelFutureListener) f -> {
                        if (!f.isSuccess()) {
                            // 连接失败你可以做重连，这里简单略过
                        }
                    });

            if (cfg.connectIntervalMs > 0) {
                Thread.sleep(cfg.connectIntervalMs);
            }
        }

        System.out.println("Started " + cfg.deviceCount + " devices, press ENTER to stop...");
        System.in.read();

        group.shutdownGracefully();
    }
}
