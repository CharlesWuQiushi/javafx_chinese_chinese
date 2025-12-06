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
    
    /**
     * 启动服务器
     */
    public void start() {
        printBanner();
        
        // Step 1: 初始化数据库（必须成功）
        System.out.println("[MAIN] Initializing database...");
        try {
            DatabaseManager.initialize();
            System.out.println("[MAIN] ✓ Database initialized successfully");
        } catch (Exception e) {
            System.err.println("[MAIN] ✗ Failed to initialize database: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
        
        // Step 2: 测试数据库连接
        try {
            if (DatabaseManager.testConnection()) {
                System.out.println("[MAIN] ✓ Database connection test passed");
            } else {
                System.err.println("[MAIN] ✗ Database connection test failed");
                System.exit(1);
            }
        } catch (Exception e) {
            System.err.println("[MAIN] ✗ Database connection test error: " + e.getMessage());
            System.exit(1);
        }
        
        // Step 3: 注册 shutdown hook
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("\n[MAIN] Shutdown signal received...");
            shutdown();
        }));
        
        // Step 4: 启动服务器
        int serverCount = (startHttps ? 1 : 0) + (startTcp ? 1 : 0);
        if (serverCount == 0) {
            System.err.println("[MAIN] No servers to start!");
            return;
        }
        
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
        
        printStartupSummary();
        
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
        System.out.println("[MAIN] Database connections closed");
        
        System.out.println("[MAIN] All services stopped. Goodbye!");
    }
    
    private void printBanner() {
        System.out.println("""
            ╔════════════════════════════════════════════════════════════╗
            ║                                                            ║
            ║     ♜  Chinese Chess Game Server  ♜                       ║
            ║                                                            ║
            ║     象  棋  游  戏  服  务  器                              ║
            ║                                                            ║
            ╚════════════════════════════════════════════════════════════╝
            """);
    }
    
    private void printStartupSummary() {
        System.out.println("\n══════════════════════════════════════════════════════════════");
        System.out.println("  Server Startup Summary");
        System.out.println("══════════════════════════════════════════════════════════════");
        
        if (startHttps) {
            System.out.println("  HTTPS Server: https://localhost:" + httpsPort);
            System.out.println("    - POST /register  (User registration)");
            System.out.println("    - POST /login     (User authentication)");
            System.out.println("    - POST /sessions  (List sessions)");
            System.out.println("    - POST /session   (Get session details)");
        }
        
        if (startTcp) {
            System.out.println("  TCP Server:   tcp://localhost:" + tcpPort + " (TLS)");
            System.out.println("    - CREATE_SESSION, JOIN_SESSION, READY");
            System.out.println("    - MOVE, UNDO, DRAW_REQUEST, DRAW_REPLY, RESIGN");
        }
        
        System.out.println("══════════════════════════════════════════════════════════════");
        System.out.println("  Press Ctrl+C to stop the server");
        System.out.println("══════════════════════════════════════════════════════════════\n");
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
              java server.ServerMain --https-port 443 --tcp-port 8000
              java server.ServerMain --tcp-only
            """);
    }
}
