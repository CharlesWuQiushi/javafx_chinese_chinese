package server;

import java.sql.*;

/**
 * PostgreSQL 数据库管理器
 * 负责连接管理和表初始化
 */
public class DatabaseManager {
    private static final String HOST = "localhost";
    private static final int PORT = 15454;
    private static final String DATABASE = "chinese_chess";
    private static final String USER = "chess_cs109";
    private static final String PASSWORD = "wu_zhang_chessSQL";

    private static Connection connection;

    public static Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            String url = String.format("jdbc:postgresql://%s:%d/%s", HOST, PORT, DATABASE);
            connection = DriverManager.getConnection(url, USER, PASSWORD);
            System.out.println("Connected to PostgreSQL database: " + DATABASE);
        }
        return connection;
    }

    public static void initialize() throws SQLException {
        Connection conn = getConnection();
        Statement stmt = conn.createStatement();

        // 创建 users 表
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
        System.out.println("Table 'users' initialized.");

        // 创建 sessions 表（对局记录）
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
        System.out.println("Table 'sessions' initialized.");

        // 创建 actions 表（所有用户行为记录）
        // action_type: INIT, MOVE, UNDO, DRAW_REQUEST, DRAW_REPLY, RESIGN, TIMEOUT 等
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
        System.out.println("Table 'actions' initialized.");

        // 创建 action_type 索引，便于按类型查询
        String createActionTypeIndex = """
            CREATE INDEX IF NOT EXISTS idx_actions_type 
            ON actions(session_id, action_type)
            """;
        stmt.execute(createActionTypeIndex);

        stmt.close();
        System.out.println("Database initialization complete.");
    }

    /**
     * 关闭数据库连接
     */
    public static void close() {
        if (connection != null) {
            try {
                connection.close();
                System.out.println("Database connection closed.");
            } catch (SQLException e) {
                e.printStackTrace();
            }
        }
    }
}
