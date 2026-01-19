package io.geekidea.boot.jt8082;

import io.geekidea.boot.jt8082.codec.Jt808ClientDecoder;
import io.geekidea.boot.jt8082.codec.Jt808ClientEncoder;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.handler.SimulatorClientHandler;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.DelimiterBasedFrameDecoder;
import io.netty.handler.timeout.IdleStateHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 客户端 pipeline 初始化器（Spring 注入）
 */
@Component
@RequiredArgsConstructor
public class SimulatorChannelInitializer extends ChannelInitializer<Channel> {

    private final SimulatorProperties props;
    private final DeviceDbSyncService dbSyncService;

    @Override
    protected void initChannel(Channel ch) {
        ChannelPipeline p = ch.pipeline();

        // 心跳：writer idle
        p.addLast("idle", new IdleStateHandler(0, props.getHeartbeatSeconds(), 0, TimeUnit.SECONDS));

        // 按 0x7e 切帧（与你服务端一致）
        p.addLast("frame", new DelimiterBasedFrameDecoder(
                1100,
                Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER}),
                Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER, JT808Const.PKG_DELIMITER})
        ));

        // JT808 编解码
        p.addLast("decoder", new Jt808ClientDecoder());
        p.addLast("encoder", new Jt808ClientEncoder());

        // 业务 handler（连接/断开时写 DB）
        p.addLast("handler", new SimulatorClientHandler(dbSyncService));
    }
}
