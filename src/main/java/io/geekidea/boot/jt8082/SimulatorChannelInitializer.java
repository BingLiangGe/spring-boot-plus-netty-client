package io.geekidea.boot.jt8082;

import io.geekidea.boot.jt8082.codec.JT808FrameDecoder;
import io.geekidea.boot.jt8082.codec.JT808FrameEncoder;
import io.geekidea.boot.jt8082.codec.Jt808ClientDecoder;
import io.geekidea.boot.jt8082.codec.Jt808ClientEncoder;
import io.geekidea.boot.jt8082.config.SimulatorProperties;
import io.geekidea.boot.jt8082.constant.JT808Const;
import io.geekidea.boot.jt8082.handler.SimulatorClientHandler;
import io.geekidea.boot.jt8082.service.DeviceDbSyncService;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPipeline;
import io.netty.handler.codec.DelimiterBasedFrameDecoder;
import io.netty.handler.timeout.IdleStateHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
@RequiredArgsConstructor
public class SimulatorChannelInitializer extends ChannelInitializer<Channel> {

    private final SimulatorProperties props;
    private final DeviceDbSyncService dbSyncService;

    private final ObjectProvider<SimulatorClientHandler> handlerProvider;


    @Override
    protected void initChannel(Channel ch) {
        ChannelPipeline p = ch.pipeline();

        // Idle：WRITER_IDLE 触发发心跳
        p.addLast("idle", new IdleStateHandler(
                0,
                props.getHeartbeatWriterIdleSec(),
                0,
                TimeUnit.SECONDS
        ));

        // 按 0x7E 切帧（会自动 strip delimiter）
        p.addLast("frame", new DelimiterBasedFrameDecoder(
                2048,
                Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER}),
                Unpooled.copiedBuffer(new byte[]{JT808Const.PKG_DELIMITER, JT808Const.PKG_DELIMITER})
        ));

        // 你原来的编解码（留着也行，不影响我们直接写 ByteBuf）
         p.addLast("decoder", new Jt808ClientDecoder());
         p.addLast("encoder", new Jt808ClientEncoder());
         p.addLast("jt808FrameDecoder", new JT808FrameDecoder());
         p.addLast("jt808FrameEncoder", new JT808FrameEncoder());

        // 业务 handler：在 WRITER_IDLE 里发心跳
        p.addLast("handler", new SimulatorClientHandler(dbSyncService, props));
    }
}
