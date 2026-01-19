package io.geekidea.boot.test;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.handler.timeout.IdleStateHandler;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

/**
 * 纯 Netty TCP 客户端（只有客户端）
 *
 * 功能：
 * 1) 连接指定 host:port
 * 2) 连接成功后打印远端地址
 * 3) 控制台输入一行，回车发送一行
 * 4) 服务端回包直接打印（UTF-8 文本）
 * 5) writerIdle 心跳：每 N 秒没写数据就自动发 "PING\n"
 * 6) 断线自动重连：指数退避（1s,2s,4s... 最大 30s）
 *
 * 使用：
 * - 直接运行 main
 * - 控制台输入：hello 回车 -> 发送
 * - 输入：quit 回车 -> 退出
 */
public class NettyTcpClientMain {

    // ==========================
    // 你要的服务端地址
    // ==========================
    private static final String HOST = "117.21.14.222";
    private static final int PORT = 62522;

    // 心跳：多少秒没写就发一次（只要你控制台不发消息，也会定时触发）
    private static final int WRITER_IDLE_SECONDS = 30;

    // 重连退避
    private static final int RECONNECT_BASE_SECONDS = 1;
    private static final int RECONNECT_MAX_SECONDS = 30;

    // Netty 事件循环组（客户端通常 1~N 线程都行；这里用默认线程数）
    private static final EventLoopGroup GROUP = new NioEventLoopGroup();

    // 当前 channel（volatile 确保多线程可见）
    private static volatile Channel CHANNEL;

    // 当前退避秒（指数增长）
    private static volatile int reconnectDelaySeconds = RECONNECT_BASE_SECONDS;

    public static void main(String[] args) throws Exception {
        Bootstrap bootstrap = new Bootstrap();
        bootstrap.group(GROUP)
                .channel(NioSocketChannel.class)
                .option(ChannelOption.TCP_NODELAY, true)       // 低延迟
                .option(ChannelOption.SO_KEEPALIVE, true)      // TCP KeepAlive（注意：不是业务心跳）
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, 8000)
                .handler(new ChannelInitializer<Channel>() {
                    @Override
                    protected void initChannel(Channel ch) {
                        ChannelPipeline p = ch.pipeline();

                        // 写空闲心跳：writer idle
                        p.addLast("idle", new IdleStateHandler(
                                0, WRITER_IDLE_SECONDS, 0, TimeUnit.SECONDS));

                        // 你的协议如果是二进制帧（长度字段/分隔符/自定义），这里再加拆包 decoder
                        // p.addLast("frameDecoder", ...);

                        p.addLast("clientHandler", new ClientHandler());
                    }
                });

        // 先连接
        connect(bootstrap);

        // 控制台输入循环
        consoleLoop();

        // 退出清理
        shutdown();
    }

    /**
     * 发起连接：成功则绑定 closeFuture -> 触发重连
     */
    private static void connect(Bootstrap bootstrap) {
        System.out.println("[CONNECT] connecting to " + HOST + ":" + PORT + " ...");

        bootstrap.connect(new InetSocketAddress(HOST, PORT))
                .addListener((ChannelFutureListener) future -> {
                    if (future.isSuccess()) {
                        CHANNEL = future.channel();
                        reconnectDelaySeconds = RECONNECT_BASE_SECONDS; // 成功后重置退避

                        System.out.println("[CONNECT] connected, remote=" + CHANNEL.remoteAddress()
                                + ", channelId=" + CHANNEL.id().asShortText());

                        // 监听断开 -> 重连
                        CHANNEL.closeFuture().addListener((ChannelFutureListener) cf -> {
                            System.out.println("[CONNECT] channel closed, will reconnect...");
                            scheduleReconnect(bootstrap);
                        });

                    } else {
                        System.out.println("[CONNECT] failed: " + future.cause());
                        scheduleReconnect(bootstrap);
                    }
                });
    }

    /**
     * 重连调度：指数退避（最大 30s）
     */
    private static void scheduleReconnect(Bootstrap bootstrap) {
        int delay = Math.min(reconnectDelaySeconds, RECONNECT_MAX_SECONDS);
        System.out.println("[RECONNECT] retry after " + delay + "s");

        // 指数增长：1,2,4,8... capped
        reconnectDelaySeconds = Math.min(reconnectDelaySeconds * 2, RECONNECT_MAX_SECONDS);

        GROUP.schedule(() -> connect(bootstrap), delay, TimeUnit.SECONDS);
    }

    /**
     * 控制台输入：一行一发
     */
    private static void consoleLoop() throws Exception {
        System.out.println("[CONSOLE] 输入一行回车发送；输入 quit 退出。");
        BufferedReader br = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));

        while (true) {
            String line = br.readLine();
            if (line == null) continue;

            String trimmed = line.trim();
            if ("quit".equalsIgnoreCase(trimmed)) {
                System.out.println("[CONSOLE] quit");
                break;
            }

            // 发送文本（带换行，方便很多服务端按行读取）
            sendText(line + "\n");
        }
    }

    /**
     * 发送文本（UTF-8）
     */
    private static void sendText(String text) {
        Channel ch = CHANNEL;
        if (ch == null || !ch.isActive()) {
            System.out.println("[SEND] not connected, drop: " + text.trim());
            return;
        }

        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        ByteBuf buf = Unpooled.wrappedBuffer(bytes);

        ch.writeAndFlush(buf).addListener((ChannelFutureListener) future -> {
            if (!future.isSuccess()) {
                System.out.println("[SEND] failed: " + future.cause());
            }
        });
    }

    /**
     * 发送十六进制（如果你是二进制协议，比如 JT808）
     * 示例：sendHex("7E020000...7E");
     */
    private static void sendHex(String hex) {
        Channel ch = CHANNEL;
        if (ch == null || !ch.isActive()) {
            System.out.println("[SEND] not connected, drop hex: " + hex);
            return;
        }

        byte[] bytes = Hex.hexToBytes(hex);
        ByteBuf buf = Unpooled.wrappedBuffer(bytes);

        ch.writeAndFlush(buf).addListener((ChannelFutureListener) future -> {
            if (!future.isSuccess()) {
                System.out.println("[SEND] hex failed: " + future.cause());
            }
        });
    }

    /**
     * 关闭
     */
    private static void shutdown() {
        System.out.println("[SHUTDOWN] closing...");

        try {
            Channel ch = CHANNEL;
            if (ch != null) {
                ch.close().syncUninterruptibly();
            }
        } finally {
            GROUP.shutdownGracefully();
        }
    }

    /**
     * 客户端 Handler：收包打印、心跳发送、异常处理
     */
    private static class ClientHandler extends SimpleChannelInboundHandler<ByteBuf> {

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            System.out.println("[EVENT] channelActive: " + ctx.channel().remoteAddress());
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            System.out.println("[EVENT] channelInactive: " + ctx.channel().remoteAddress());
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, ByteBuf msg) {
            // SimpleChannelInboundHandler 会自动 release（这里别手动 release）
            byte[] bytes = new byte[msg.readableBytes()];
            msg.readBytes(bytes);

            // 按 UTF-8 打印（如果你是二进制协议，改成打印 hex）
            String text = new String(bytes, StandardCharsets.UTF_8);
            System.out.println("[RECV] " + text.trim());

            // 如果你希望把二进制也打印出来：
            // System.out.println("[RECV_HEX] " + Hex.bytesToHex(bytes));
        }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
            // 心跳：writer idle
            if (evt instanceof IdleStateEvent) {
                IdleStateEvent e = (IdleStateEvent) evt;
                if (e.state() == IdleState.WRITER_IDLE) {
                    // 这里按你的服务端协议改心跳内容
                    System.out.println("[HEARTBEAT] writer idle -> send PING");
                    sendText("PING\n");

                    // 如果你的心跳是二进制：
                    // sendHex("7E0002000000000000007E"); // 示例，别照抄
                }
            }
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            System.out.println("[ERROR] " + cause.getMessage());
            cause.printStackTrace();
            ctx.close();
        }
    }

    /**
     * 十六进制工具（给二进制协议用）
     */
    private static class Hex {
        static byte[] hexToBytes(String hex) {
            if (hex == null) return new byte[0];
            String s = hex.trim().replace(" ", "").replace("\n", "").replace("\r", "");
            if (s.isEmpty()) return new byte[0];
            if ((s.length() & 1) == 1) s = "0" + s;

            int len = s.length() / 2;
            byte[] out = new byte[len];
            for (int i = 0; i < len; i++) {
                int hi = Character.digit(s.charAt(i * 2), 16);
                int lo = Character.digit(s.charAt(i * 2 + 1), 16);
                if (hi < 0 || lo < 0) throw new IllegalArgumentException("非法 hex: " + hex);
                out[i] = (byte) ((hi << 4) | lo);
            }
            return out;
        }

        static String bytesToHex(byte[] bytes) {
            if (bytes == null) return "";
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString().toUpperCase();
        }
    }
}
