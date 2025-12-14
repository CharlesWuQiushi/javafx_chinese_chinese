package server;

import client.ServerConfig;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.*;
import io.netty.handler.ssl.SslContext;
import io.netty.handler.ssl.SslContextBuilder;
import io.netty.handler.ssl.util.SelfSignedCertificate;

public class NettyHttpsServer {
    private final int port;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;

    public NettyHttpsServer(int port) {
        this.port = port;
    }

    public void start() throws Exception {
        try {
            DatabaseManager.initialize();
            assert (DatabaseManager.testConnection());
        } catch (Exception e) {
            System.err.println("[HTTPS] ERROR: Failed to initialize database: " + e.getMessage());
            System.err.println("[HTTPS] ERROR: HTTPS server not started.");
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
                            p.addLast(sslCtx.newHandler(ch.alloc()));
                        }
                        p.addLast(new HttpServerCodec());
                        p.addLast(new HttpObjectAggregator(65536));
                        p.addLast(new HttpRequestHandler());
                    }
                })
                .option(ChannelOption.SO_BACKLOG, 128)
                .childOption(ChannelOption.SO_KEEPALIVE, true);

            ChannelFuture f = b.bind(port).sync();
            String scheme = ServerConfig.USE_PLAINTEXT ? "http" : "https";
            System.out.println("[HTTPS] " + scheme.toUpperCase() + " Server started on port " + port);
            System.out.println("[HTTPS] Endpoints:");
            System.out.println("[HTTPS]   POST " + scheme + "://localhost:" + port + "/register");
            System.out.println("[HTTPS]   POST " + scheme + "://localhost:" + port + "/login");
            System.out.println("[HTTPS]   POST " + scheme + "://localhost:" + port + "/sessions");
            System.out.println("[HTTPS]   POST " + scheme + "://localhost:" + port + "/session");
            f.channel().closeFuture().sync();
        } finally {
            shutdown();
        }
    }

    public void shutdown() {
        System.out.println("[HTTPS] Shutting down HTTPS server...");
        
        // 在每个 EventLoop 线程中关闭数据库连接
        if (workerGroup != null) {
            workerGroup.forEach(eventLoop -> {
                eventLoop.execute(DatabaseManager::closeThreadConnection);
            });
            workerGroup.shutdownGracefully();
        }
        if (bossGroup != null) {
            bossGroup.shutdownGracefully();
        }
        System.out.println("[HTTPS] HTTPS server shutdown complete.");
    }

    public static void main(String[] args) throws Exception {
        int port = 8443;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        new NettyHttpsServer(port).start();
    }
}
