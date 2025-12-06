package server;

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
        } catch (Exception e) {
            System.err.println("Failed to initialize database: " + e.getMessage());
            System.err.println("TCP server not started.");
            return;
        }
        SelfSignedCertificate ssc = new SelfSignedCertificate();
        SslContext sslCtx = SslContextBuilder.forServer(ssc.certificate(), ssc.privateKey()).build();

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
                        p.addLast("ssl", sslCtx.newHandler(ch.alloc()));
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
            
            System.out.println("===========================================");
            System.out.println("  Secure TCP Server started on port " + port);
            System.out.println("  TLS/SSL encryption enabled");
            System.out.println("===========================================");
            System.out.println("Available commands:");
            System.out.println("  Phase 1 (Session Setup):");
            System.out.println("    - CREATE_SESSION");
            System.out.println("    - JOIN_SESSION");
            System.out.println("    - READY");
            System.out.println("  Phase 2 (Gameplay):");
            System.out.println("    - MOVE");
            System.out.println("    - UNDO");
            System.out.println("    - DRAW_REQUEST");
            System.out.println("    - DRAW_REPLY");
            System.out.println("    - RESIGN");
            System.out.println("===========================================");

            f.channel().closeFuture().sync();
        } finally {
            shutdown();
        }
    }

    public void shutdown() {
        System.out.println("Shutting down TCP server...");
        if (serverChannel != null) {
            serverChannel.close();
        }
        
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
        // 清理连接注册表
        ConnectionRegistry.clear();
        System.out.println("TCP server shutdown complete.");
    }

    public static void main(String[] args) throws Exception {
        int port = 9000;
        if (args.length > 0) {
            port = Integer.parseInt(args[0]);
        }
        new NettyTcpServer(port).start();
    }
}
