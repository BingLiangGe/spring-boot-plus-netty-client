package com.yunji.simulator.jt808;

import com.yunji.hygiene.codec.JT808Encoder;
import com.yunji.hygiene.constant.JT808Const;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.socket.SocketChannel;
import io.netty.handler.codec.DelimiterBasedFrameDecoder;
import io.netty.handler.timeout.IdleStateHandler;

import java.util.concurrent.TimeUnit;

public class SimulatorClientInitializer extends ChannelInitializer<SocketChannel> {

    private final SimulatorHandler handler;

    public SimulatorClientInitializer(SimulatorHandler handler) {
        this.handler = handler;
    }

    @Override
    protected void initChannel(SocketChannel ch) {
        ChannelPipeline p = ch.pipeline();

        // 这里 idle 只做可选（你也可以不用，直接 schedule 心跳）
        p.addLast(new IdleStateHandler(0, 0, 0, TimeUnit.SECONDS));

        // 服务端同款：按 0x7e 分隔出完整帧（最大 1100）
        p.addLast(new DelimiterBasedFrameDecoder(
                1100,
                Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER}),
                Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER, JT808Const.PKG_DELIMITER})
        ));

        // 客户端解码器（支持 0x8100/0x8001）
        p.addLast(new ClientJT808Decoder());

        // 复用你工程 Encoder（负责校验/转义/7e）
        p.addLast(new JT808Encoder());

        // 业务 handler
        p.addLast(handler);
    }
}
