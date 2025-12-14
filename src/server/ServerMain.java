package server;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class ServerMain {
    private static final int DEFAULT_HTTPS_PORT = 8443;
    private static final int DEFAULT_TCP_PORT = 9000;

    private final int httpsPort;
    private final int tcpPort;

    private NettyHttpsServer httpsServer;
    private NettyTcpServer tcpServer;
    private ExecutorService serverExecutor;

    public ServerMain(int httpsPort, int tcpPort) {
        this.httpsPort = httpsPort;
        this.tcpPort = tcpPort;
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

        serverExecutor = Executors.newFixedThreadPool(2);
        CountDownLatch startupLatch = new CountDownLatch(2);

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
        try {
            startupLatch.await();
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        try {
            serverExecutor.awaitTermination(Long.MAX_VALUE, TimeUnit.DAYS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void shutdown() {
        System.out.println("[MAIN] Shutting down servers...");
        httpsServer.shutdown();
        System.out.println("[MAIN] HTTPS server stopped");
        tcpServer.shutdown();
        System.out.println("[MAIN] TCP server stopped");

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
                ╔════════════════════════════════════╗
                ║     Chinese Chess Game Server      ║
                ╚════════════════════════════════════╝
                """);
    }

    public static void main(String[] args) {
        int httpsPort = DEFAULT_HTTPS_PORT;
        int tcpPort = DEFAULT_TCP_PORT;

        // 解析命令行参数
        for (int i = 0; i < args.length; i++) 
            switch (args[i]) {
                case "--https-port" -> {
                    if (i + 1 < args.length)
                        httpsPort = Integer.parseInt(args[++i]);
                }
                case "--tcp-port" -> {
                    if (i + 1 < args.length)
                        tcpPort = Integer.parseInt(args[++i]);
                }
            }
        new ServerMain(httpsPort, tcpPort).start();
    }
}
