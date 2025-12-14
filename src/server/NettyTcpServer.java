package server;

import client.ServerConfig;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.json.JsonObjectDecoder;
import io.netty.handler.codec.string.StringDecoder;
import io.netty.handler.codec.string.StringEncoder;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.util.SelfSignedCertificate;
import io.netty.handler.timeout.IdleStateHandler;
import io.netty.util.CharsetUtil;

import java.util.concurrent.TimeUnit;

public class NettyTcpServer {
    private final int port;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;

    public NettyTcpServer(int port) {
        this.port = port;
    }

    public void start() throws Exception {
        // 确保数据库已初始化
        try {
            DatabaseManager.initialize();
            assert (DatabaseManager.testConnection());
        } catch (Exception e) {
            System.err.println("[TCP] ERROR: Failed to initialize database: " + e.getMessage());
            System.err.println("[TCP] ERROR: TCP server not started.");
            return;
        }
        SslContext sslCtx = null;
        if (!ServerConfig.USE_PLAINTEXT) {
            SelfSignedCertificate ssc = new SelfSignedCertificate();
            sslCtx = SslContextBuilder.forServer(ssc.certificate(), ssc.privateKey()).build();
        }

        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        try {
            ServerBootstrap b = new ServerBootstrap();
            b.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ChannelPipeline p = ch.pipeline();
                        if (sslCtx != null) {
                            p.addLast("ssl", sslCtx.newHandler(ch.alloc()));
                        }
                        p.addLast("idle", new IdleStateHandler(60, 30, 0, TimeUnit.SECONDS));
                        p.addLast("jsonDecoder", new JsonObjectDecoder());
                        p.addLast("stringDecoder", new StringDecoder(CharsetUtil.UTF_8));
                        p.addLast("stringEncoder", new StringEncoder(CharsetUtil.UTF_8));
                        p.addLast("handler", new TcpCommandHandler());
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true)
                .childOption(ChannelOption.TCP_NODELAY, true);

            ChannelFuture f = b.bind(port).sync();
            serverChannel = f.channel();

            System.out.println("[TCP] TCP Server started on port " + port);
            if (ServerConfig.USE_PLAINTEXT) {
                System.out.println("[TCP] Running in plaintext (no TLS)");
            } else {
                System.out.println("[TCP] TLS/SSL encryption enabled");
            }

            f.channel().closeFuture().sync();
        } finally {
            shutdown();
        }
    }

    public void shutdown() {
        System.out.println("[TCP] Shutting down TCP server...");
        if (serverChannel != null) {
            serverChannel.close();
        }

        if (workerGroup != null) {
            workerGroup.forEach(eventLoop -> {
                eventLoop.execute(DatabaseManager::closeThreadConnection);
            });
            workerGroup.shutdownGracefully();
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully();
        }
        ConnectionRegistry.clear();
        System.out.println("[TCP] TCP server shutdown complete.");
    }

    public static void main(String[] args) throws Exception {
        int port = 9000;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        new NettyTcpServer(port).start();
    }
}
