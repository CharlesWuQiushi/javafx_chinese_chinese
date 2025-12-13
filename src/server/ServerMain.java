package server;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 服务器统一入口点
 * 
 * 用法:
 *   java server.ServerMain               - 启动所有服务器（默认端口）
 *   java server.ServerMain --https-only  - 仅启动 HTTPS 服务器
 *   java server.ServerMain --tcp-only    - 仅启动 TCP 服务器
 *   java server.ServerMain --https-port 8443 --tcp-port 9000
 * 
 * 启动顺序:
 *   1. 初始化 DatabaseManager（必须成功，否则退出）
 *   2. 并行启动 HTTPS 和 TCP 服务器
 *   3. 注册 shutdown hook 用于优雅关闭
 */
public class ServerMain {
    private static final int DEFAULT_HTTPS_PORT = 8443;
    private static final int DEFAULT_TCP_PORT = 9000;
    
    private final int httpsPort;
    private final int tcpPort;
    private final boolean startHttps;
    private final boolean startTcp;
    
    private NettyHttpsServer httpsServer;
    private NettyTcpServer tcpServer;
    private ExecutorService serverExecutor;
    
    public ServerMain(int httpsPort, int tcpPort, boolean startHttps, boolean startTcp) {
        this.httpsPort = httpsPort;
        this.tcpPort = tcpPort;
        this.startHttps = startHttps;
        this.startTcp = startTcp;
    }

    public void start() {
        printBanner();
        
        System.out.println("[MAIN] Initializing database...");
        try {
            DatabaseManager.initialize();
            System.out.println("[MAIN] INFO: Database initialized successfully");
            assert (DatabaseManager.testConnection());
            System.out.println("[MAIN] INFO: Database connection test passed");
        } catch (Exception e) {
            System.err.println("[MAIN] ERROR: Failed to initialize or connect to database: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[MAIN] INFO: Shutdown signal received...");
            shutdown();
        }));

        int serverCount = (startHttps ? 1 : 0) + (startTcp ? 1 : 0);

        serverExecutor = Executors.newFixedThreadPool(serverCount);
        CountDownLatch startupLatch = new CountDownLatch(serverCount);

        if (startHttps) {
            httpsServer = new NettyHttpsServer(httpsPort);
            serverExecutor.submit(() -> {
                try {
                    startupLatch.countDown();
                    httpsServer.start();
                } catch (Exception e) {
                    System.err.println("[MAIN] HTTPS server error: " + e.getMessage());
                    e.printStackTrace();
                }
            });
        }
        
        if (startTcp) {
            tcpServer = new NettyTcpServer(tcpPort);
            serverExecutor.submit(() -> {
                try {
                    startupLatch.countDown();
                    tcpServer.start();
                } catch (Exception e) {
                    System.err.println("[MAIN] TCP server error: " + e.getMessage());
                    e.printStackTrace();
                }
            });
        }

        // 等待服务器线程启动
        try {
            startupLatch.await();
            Thread.sleep(500); // 给服务器时间绑定端口
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        
        // 保持主线程运行
        try {
            serverExecutor.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    
    /**
     * 优雅关闭所有服务器
     */
    public void shutdown() {
        System.out.println("[MAIN] Shutting down servers...");
        
        if (httpsServer != null) {
            httpsServer.shutdown();
            System.out.println("[MAIN] HTTPS server stopped");
        }
        
        if (tcpServer != null) {
            tcpServer.shutdown();
            System.out.println("[MAIN] TCP server stopped");
        }
        
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
        
        // 关闭数据库连接
        DatabaseManager.shutdown();
        System.out.println("[MAIN] Database connections closed.");
        System.out.println("[MAIN] All services stopped. Goodbye!");
    }
    
    private void printBanner() {
        System.out.println("""
            ╔══════════════════════════════════════╗
            ║     Chinese Chess Game Server        ║
            ╚══════════════════════════════════════╝
            """);
    }

    public static void main(String[] args) {
        int httpsPort = DEFAULT_HTTPS_PORT;
        int tcpPort = DEFAULT_TCP_PORT;
        boolean startHttps = true;
        boolean startTcp = true;
        
        // 解析命令行参数
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--https-only" -> {
                    startHttps = true;
                    startTcp = false;
                }
                case "--tcp-only" -> {
                    startHttps = false;
                    startTcp = true;
                }
                case "--https-port" -> {
                    if (i + 1 < args.length) {
                        httpsPort = Integer.parseInt(args[++i]);
                    }
                }
                case "--tcp-port" -> {
                    if (i + 1 < args.length) {
                        tcpPort = Integer.parseInt(args[++i]);
                    }
                }
                case "--help", "-h" -> {
                    printHelp();
                    return;
                }
            }
        }

        new ServerMain(httpsPort, tcpPort, startHttps, startTcp).start();
    }
    
    private static void printHelp() {
        System.out.println("""
            Chinese Chess Game Server
            
            Usage: java server.ServerMain [options]
            
            Options:
              --https-only          Start only the HTTPS server
              --tcp-only            Start only the TCP server
              --https-port <port>   Set HTTPS server port (default: 8443)
              --tcp-port <port>     Set TCP server port (default: 9000)
              -h, --help            Show this help message
            
            Examples:
              java server.ServerMain
              java server.ServerMain --https-port 8443 --tcp-port 9000
              java server.ServerMain --tcp-only
            """);
    }
}
