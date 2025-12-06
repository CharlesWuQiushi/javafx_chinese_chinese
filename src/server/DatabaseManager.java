package server;

import java.sql.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 数据库管理器
 * 
 * 线程安全设计：
 * - 使用 ThreadLocal 为每个线程提供独立的 Connection
 * - 使用 AtomicBoolean 保证 loaded 状态的原子性
 * - 使用 ReentrantLock 保护初始化过程
 * - 返回 NonClosingConnection 包装器，防止 try-with-resources 关闭连接
 * 
 * 可独立启动用于测试和维护
 */
public class DatabaseManager {
    private static final String HOST = "localhost";
    private static final int PORT = 15454;
    private static final String DATABASE = "chinese_chess";
    private static final String USER = "chess_cs109";
    private static final String PASSWORD = "wu_zhang_chessSQL";

    // 线程安全：每个线程独立的连接
    private static final ThreadLocal<Connection> threadConnection = new ThreadLocal<>();
    
    // 线程安全：原子布尔值
    private static final AtomicBoolean loaded = new AtomicBoolean(false);
    
    // 线程安全：初始化锁
    private static final ReentrantLock initLock = new ReentrantLock();

    /**
     * 获取当前线程的数据库连接（线程安全）
     * 
     * 返回的连接是包装过的，调用 close() 不会真正关闭连接，
     * 因此可以安全地用于 try-with-resources 语法。
     */
    public static Connection getConnection() throws SQLException {
        if (!loaded.get()) {
            throw new SQLException("DatabaseManager not initialized. Call initialize() first.");
        }
        
        Connection conn = threadConnection.get();
        if (conn == null || conn.isClosed()) {
            conn = createNewConnection();
            threadConnection.set(conn);
        }
        // 返回包装连接，close() 不会真正关闭（使用动态代理避免实现大量委托方法）
        return createNonClosingConnection(conn);
    }

    /**
     * 创建新的数据库连接
     */
    private static Connection createNewConnection() throws SQLException {
        String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
        Connection conn = DriverManager.getConnection(url, USER, PASSWORD);
        System.out.println("[DB] Thread " + Thread.currentThread().getName() + " connected to " + DATABASE);
        return conn;
    }

    /**
     * 检查是否已初始化
     */
    public static boolean isLoaded() {
        return loaded.get();
    }

    /**
     * 初始化数据库（线程安全，幂等）
     */
    public static void initialize() throws SQLException {
        // 快速路径：已经初始化
        if (loaded.get()) {
            return;
        }
        
        // 慢速路径：加锁初始化
        initLock.lock();
        try {
            // 双重检查
            if (loaded.get()) {
                return;
            }
            
            doInitialize();
            loaded.set(true);
            
        } finally {
            initLock.unlock();
        }
    }

    /**
     * 执行实际的初始化（创建表结构）
     */
    private static void doInitialize() throws SQLException {
        // 临时创建连接用于初始化
        String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
        try (Connection conn = DriverManager.getConnection(url, USER, PASSWORD);
             Statement stmt = conn.createStatement()) {
            
            System.out.println("[DB] Initializing database schema...");

            String createUsersTable = """
                CREATE TABLE IF NOT EXISTS users (
                    user_id UUID PRIMARY KEY,
                    username VARCHAR(50) UNIQUE NOT NULL,
                    derived_key BYTEA NOT NULL,
                    salt BYTEA NOT NULL,
                    token VARCHAR(64),
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    last_login TIMESTAMP
                )
                """;
            stmt.execute(createUsersTable);
            System.out.println("[DB] Table 'users' ready.");

            String createSessionsTable = """
                CREATE TABLE IF NOT EXISTS sessions (
                    session_id UUID PRIMARY KEY,
                    red_player_id UUID REFERENCES users(user_id),
                    black_player_id UUID REFERENCES users(user_id),
                    current_side VARCHAR(5) DEFAULT 'RED',
                    fen_code TEXT,
                    status VARCHAR(20) DEFAULT 'WAITING',
                    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    ended_at TIMESTAMP
                )
                """;
            stmt.execute(createSessionsTable);
            System.out.println("[DB] Table 'sessions' ready.");

            String createActionsTable = """
                CREATE TABLE IF NOT EXISTS actions (
                    action_id SERIAL PRIMARY KEY,
                    session_id UUID REFERENCES sessions(session_id),
                    player_id UUID REFERENCES users(user_id),
                    action_number INT NOT NULL,
                    action_type VARCHAR(20) NOT NULL,
                    -- MOVE 专用字段
                    from_x INT,
                    from_y INT,
                    to_x INT,
                    to_y INT,
                    notation_chn VARCHAR(10),
                    notation_eng VARCHAR(10),
                    -- INIT 专用字段
                    fen_code TEXT,
                    -- DRAW_REPLY 专用字段
                    accepted BOOLEAN,
                    -- 通用字段
                    timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                )
                """;
            stmt.execute(createActionsTable);
            System.out.println("[DB] Table 'actions' ready.");

            String createActionTypeIndex = """
                CREATE INDEX IF NOT EXISTS idx_actions_type 
                ON actions(session_id, action_type)
                """;
            stmt.execute(createActionTypeIndex);
            
            System.out.println("[DB] Database initialization complete.");
        }
    }

    /**
     * 关闭当前线程的连接
     */
    public static void closeThreadConnection() {
        Connection conn = threadConnection.get();
        if (conn != null) {
            try {
                conn.close();
                System.out.println("[DB] Thread " + Thread.currentThread().getName() + " connection closed.");
            } catch (SQLException e) {
                e.printStackTrace();
            } finally {
                threadConnection.remove();
            }
        }
    }

    /**
     * 关闭数据库管理器（清理所有资源）
     */
    public static void shutdown() {
        initLock.lock();
        try {
            loaded.set(false);
            closeThreadConnection();
            System.out.println("[DB] DatabaseManager shutdown complete.");
        } finally {
            initLock.unlock();
        }
    }

    // ==================== Helper Functions ====================

    /**
     * 返回一个包装的 Connection：对除了 close() 之外的所有方法，都会委托到底层连接；
     * close() 调用会被吞掉，从而允许代码在 try-with-resources 中使用而不会真正关闭线程复用的连接。
     */
    private static Connection createNonClosingConnection(Connection delegate) {
        InvocationHandler handler = (proxy, method, args) -> {
            if ("close".equals(method.getName()) && method.getParameterCount() == 0) {
                // 吞掉 close 调用
                return null;
            }
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                // 拆包底层异常
                throw e.getTargetException();
            }
        };

        return (Connection) Proxy.newProxyInstance(
            DatabaseManager.class.getClassLoader(),
            new Class<?>[] { Connection.class },
            handler
        );
    }

    /**
     * 测试数据库连接
     */
    public static boolean testConnection() {
        try {
            String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
            try (Connection conn = DriverManager.getConnection(url, USER, PASSWORD)) {
                return conn.isValid(5);
            }
        } catch (SQLException e) {
            System.err.println("[DB] Connection test failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * 获取数据库统计信息
     */
    public static String getStats() throws SQLException {
        if (!loaded.get()) {
            return "Database not initialized";
        }
        
        try (Connection conn = createNewConnection();
             Statement stmt = conn.createStatement()) {
            
            StringBuilder sb = new StringBuilder();
            sb.append("=== Database Statistics ===\n");
            
            // 用户数量
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM users")) {
                if (rs.next()) {
                    sb.append("Users: ").append(rs.getInt(1)).append("\n");
                }
            }
            
            // 对局数量（按状态分组）
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT status, COUNT(*) FROM sessions GROUP BY status ORDER BY status")) {
                sb.append("Sessions:\n");
                while (rs.next()) {
                    sb.append("  ").append(rs.getString(1)).append(": ").append(rs.getInt(2)).append("\n");
                }
            }
            
            // 行动数量
            try (ResultSet rs = stmt.executeQuery("SELECT COUNT(*) FROM actions")) {
                if (rs.next()) {
                    sb.append("Total Actions: ").append(rs.getInt(1)).append("\n");
                }
            }
            
            return sb.toString();
        }
    }

    /**
     * 执行原始 SQL 查询（用于调试）
     */
    public static void executeQuery(String sql) throws SQLException {
        if (!loaded.get()) {
            throw new SQLException("Database not initialized");
        }
        
        try (Connection conn = createNewConnection();
             Statement stmt = conn.createStatement()) {
            
            if (sql.trim().toUpperCase().startsWith("SELECT")) {
                try (ResultSet rs = stmt.executeQuery(sql)) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int cols = meta.getColumnCount();
                    
                    // 打印列名
                    for (int i = 1; i <= cols; i++) {
                        System.out.print(meta.getColumnName(i) + "\t");
                    }
                    System.out.println();
                    System.out.println("-".repeat(cols * 20));
                    
                    // 打印数据
                    while (rs.next()) {
                        for (int i = 1; i <= cols; i++) {
                            Object val = rs.getObject(i);
                            System.out.print((val != null ? val.toString() : "NULL") + "\t");
                        }
                        System.out.println();
                    }
                }
            } else {
                int affected = stmt.executeUpdate(sql);
                System.out.println("Affected rows: " + affected);
            }
        }
    }

    /**
     * 清空所有数据（危险操作，仅用于测试）
     */
    public static void clearAllData() throws SQLException {
        if (!loaded.get()) {
            throw new SQLException("Database not initialized");
        }
        
        try (Connection conn = createNewConnection();
             Statement stmt = conn.createStatement()) {
            
            System.out.println("[DB] WARNING: Clearing all data...");
            stmt.execute("DELETE FROM actions");
            stmt.execute("DELETE FROM sessions");
            stmt.execute("DELETE FROM users");
            System.out.println("[DB] All data cleared.");
        }
    }

    /**
     * 重置数据库（删除并重建所有表）
     */
    public static void resetDatabase() throws SQLException {
        initLock.lock();
        try {
            String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
            try (Connection conn = DriverManager.getConnection(url, USER, PASSWORD);
                 Statement stmt = conn.createStatement()) {
                
                System.out.println("[DB] WARNING: Resetting database...");
                stmt.execute("DROP TABLE IF EXISTS actions CASCADE");
                stmt.execute("DROP TABLE IF EXISTS sessions CASCADE");
                stmt.execute("DROP TABLE IF EXISTS users CASCADE");
                System.out.println("[DB] All tables dropped.");
            }
            
            loaded.set(false);
            doInitialize();
            loaded.set(true);
            System.out.println("[DB] Database reset complete.");
            
        } finally {
            initLock.unlock();
        }
    }

    // ==================== 独立启动入口 ====================

    /**
     * 独立启动入口 - 用于数据库管理和测试
     */
    public static void main(String[] args) {
        System.out.println("===========================================");
        System.out.println("  Chinese Chess Database Manager");
        System.out.println("===========================================");
        
        // 解析命令行参数
        String command = args.length > 0 ? args[0].toLowerCase() : "status";
        
        try {
            switch (command) {
                case "init" -> {
                    System.out.println("Initializing database...");
                    initialize();
                    System.out.println("Done.");
                }
                case "status" -> {
                    if (testConnection()) {
                        System.out.println("Connection: OK");
                        initialize();
                        System.out.println(getStats());
                    } else {
                        System.out.println("Connection: FAILED");
                    }
                }
                case "stats" -> {
                    initialize();
                    System.out.println(getStats());
                }
                case "reset" -> {
                    System.out.println("WARNING: This will delete ALL data!");
                    System.out.print("Type 'YES' to confirm: ");
                    try (var scanner = new java.util.Scanner(System.in)) {
                        if ("YES".equals(scanner.nextLine())) {
                            initialize();
                            resetDatabase();
                        } else {
                            System.out.println("Cancelled.");
                        }
                    }
                }
                case "clear" -> {
                    System.out.println("WARNING: This will delete all data but keep tables!");
                    System.out.print("Type 'YES' to confirm: ");
                    try (var scanner = new java.util.Scanner(System.in)) {
                        if ("YES".equals(scanner.nextLine())) {
                            initialize();
                            clearAllData();
                        } else {
                            System.out.println("Cancelled.");
                        }
                    }
                }
                case "query" -> {
                    if (args.length < 2) {
                        System.out.println("Usage: query <SQL>");
                        return;
                    }
                    initialize();
                    String sql = String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length));
                    executeQuery(sql);
                }
                case "shell" -> {
                    System.out.println("Interactive SQL shell. Type 'exit' to quit.");
                    initialize();
                    try (var scanner = new java.util.Scanner(System.in)) {
                        while (true) {
                            System.out.print("sql> ");
                            String line = scanner.nextLine().trim();
                            if (line.equalsIgnoreCase("exit") || line.equalsIgnoreCase("quit")) {
                                break;
                            }
                            if (line.isEmpty()) continue;
                            try {
                                executeQuery(line);
                            } catch (SQLException e) {
                                System.err.println("Error: " + e.getMessage());
                            }
                        }
                    }
                }
                default -> {
                    System.out.println("Usage: DatabaseManager <command>");
                    System.out.println();
                    System.out.println("Commands:");
                    System.out.println("  init    - Initialize database tables");
                    System.out.println("  status  - Show connection status and stats (default)");
                    System.out.println("  stats   - Show database statistics");
                    System.out.println("  reset   - Drop and recreate all tables (DANGEROUS)");
                    System.out.println("  clear   - Delete all data, keep tables (DANGEROUS)");
                    System.out.println("  query   - Execute a SQL query");
                    System.out.println("  shell   - Interactive SQL shell");
                }
            }
        } catch (SQLException e) {
            System.err.println("Database error: " + e.getMessage());
            e.printStackTrace();
        } finally {
            shutdown();
        }
    }
}
