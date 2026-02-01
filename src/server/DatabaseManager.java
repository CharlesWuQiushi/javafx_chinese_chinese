package server;

import java.sql.*;
import java.lang.reflect.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

public class DatabaseManager {
    private static final String HOST = "localhost";
    private static final int PORT = 15454;
    private static final String DATABASE = "chinese_chess";
    private static final String USER = "chess_cs109";
    private static final String PASSWORD = "wu_zhang_chessSQL";

    private static final ThreadLocal<Connection> threadConnection = new ThreadLocal<>();
    private static boolean loaded = false;

    public static Connection getConnection() throws SQLException {
        if (!loaded) {
            throw new SQLException("DatabaseManager not initialized. Call initialize() first.");
        }

        Connection conn = threadConnection.get();
        if (conn == null || conn.isClosed()) {
            conn = createNewConnection();
            threadConnection.set(conn);
        }
        return createNonClosingConnection(conn);
    }

    private static Connection createNewConnection() throws SQLException {
        String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
        Connection conn = DriverManager.getConnection(url, USER, PASSWORD);
        System.out.println("[DB] Thread " + Thread.currentThread().getName() + " connected to " + DATABASE);
        return conn;
    }

    public static boolean isLoaded() {
        return loaded;
    }

    public static void initialize() throws SQLException {
        if (loaded)
            return;
        doInitialize();
        loaded = true;
    }

    private static void doInitialize() throws SQLException {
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
                        red_player_name VARCHAR(50),
                        black_player_name VARCHAR(50),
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
                        -- MOVE 专用
                        from_x INT,
                        from_y INT,
                        to_x INT,
                        to_y INT,
                        notation_chn VARCHAR(10),
                        notation_eng VARCHAR(10),
                        -- INIT 专用
                        fen_code TEXT,
                        -- DRAW_REPLY 专用
                        accepted BOOLEAN,
                        -- 通用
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

    public static void shutdown() {
        loaded = false;
        closeThreadConnection();
        System.out.println("[DB] DatabaseManager shutdown complete.");
    }

    private static Connection createNonClosingConnection(Connection delegate) {
        InvocationHandler handler = (proxy, method, args) -> {
            if ("close".equals(method.getName()) && method.getParameterCount() == 0) {
                return null;
            }
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            }
        };

        return (Connection) Proxy.newProxyInstance(
                DatabaseManager.class.getClassLoader(),
                new Class<?>[] { Connection.class },
                handler);
    }

    /* Internal Helpers */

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

    public static void executeQuery(String sql) throws SQLException {
        if (!loaded) {
            throw new SQLException("Database not initialized");
        }

        try (Connection conn = createNewConnection();
                Statement stmt = conn.createStatement()) {

            if (sql.trim().toUpperCase().startsWith("SELECT")) {
                try (ResultSet rs = stmt.executeQuery(sql)) {
                    ResultSetMetaData meta = rs.getMetaData();
                    int cols = meta.getColumnCount();

                    for (int i = 1; i <= cols; i++) {
                        System.out.print(meta.getColumnName(i) + "\t");
                    }
                    System.out.println();
                    System.out.println("-".repeat(cols * 20));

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

    public static void clearAllData() throws SQLException {
        if (!loaded) {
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

    public static void resetDatabase() throws SQLException {
        String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
        try (Connection conn = DriverManager.getConnection(url, USER, PASSWORD);
                Statement stmt = conn.createStatement()) {

            System.out.println("[DB] WARNING: Resetting database...");
            stmt.execute("DROP TABLE IF EXISTS actions CASCADE");
            stmt.execute("DROP TABLE IF EXISTS sessions CASCADE");
            stmt.execute("DROP TABLE IF EXISTS users CASCADE");
            System.out.println("[DB] All tables dropped.");
        }

        doInitialize();
        System.out.println("[DB] Database reset complete.");
    }
}
