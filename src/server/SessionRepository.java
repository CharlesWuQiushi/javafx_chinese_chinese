package server;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Session 数据访问层
 * 负责 Session 的数据库 CRUD 操作
 */
public class SessionRepository {

    /**
     * 一次查询最多返回的 session 数量
     */
    public static final int MAX_SESSION_PER_QUERY = 50;

    /**
     * Session 记录（数据库行的 POJO 表示）
     */
    public static class SessionRecord {
        public UUID sessionId;
        public UUID redPlayerId;
        public UUID blackPlayerId;
        public String currentSide;
        public String fenCode;
        public String status;
        public Timestamp createdAt;
        public Timestamp endedAt;

        public String toJson() {
            return String.format(
                "{\"sessionId\": \"%s\", \"redPlayerId\": \"%s\", \"blackPlayerId\": \"%s\", " +
                "\"currentSide\": \"%s\", \"status\": \"%s\", \"createdAt\": \"%s\"}",
                sessionId,
                redPlayerId != null ? redPlayerId.toString() : "null",
                blackPlayerId != null ? blackPlayerId.toString() : "null",
                currentSide,
                status,
                createdAt != null ? createdAt.toString() : "null"
            );
        }
    }

    /**
     * 查询用户参与的对局列表
     * @param userId 当前用户 ID
     * @param opponentUsername 对手用户名（可选，为 null 时不筛选）
     * @param start 起始索引（0-based）
     * @param end 结束索引（inclusive）
     * @return 对局列表
     */
    public static List<SessionRecord> findSessionsByUser(
            UUID userId, 
            String opponentUsername, 
            int start, 
            int end) throws SQLException {
        
        // 限制查询数量
        int limit = Math.min(end - start + 1, MAX_SESSION_PER_QUERY);
        if (limit <= 0) {
            return new ArrayList<>();
        }

        StringBuilder sqlBuilder = new StringBuilder();
        sqlBuilder.append("""
            SELECT s.* FROM sessions s
            WHERE (s.red_player_id = ? OR s.black_player_id = ?)
            """);

        // 如果指定了对手用户名，添加筛选条件
        if (opponentUsername != null && !opponentUsername.isBlank()) {
            sqlBuilder.append("""
                AND (
                    (s.red_player_id = ? AND s.black_player_id = (SELECT user_id FROM users WHERE username = ?))
                    OR
                    (s.black_player_id = ? AND s.red_player_id = (SELECT user_id FROM users WHERE username = ?))
                )
                """);
        }

        sqlBuilder.append("""
            ORDER BY s.created_at DESC
            LIMIT ? OFFSET ?
            """);

        List<SessionRecord> sessions = new ArrayList<>();

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sqlBuilder.toString())) {
            
            int paramIndex = 1;
            ps.setObject(paramIndex++, userId);
            ps.setObject(paramIndex++, userId);

            if (opponentUsername != null && !opponentUsername.isBlank()) {
                ps.setObject(paramIndex++, userId);
                ps.setString(paramIndex++, opponentUsername);
                ps.setObject(paramIndex++, userId);
                ps.setString(paramIndex++, opponentUsername);
            }

            ps.setInt(paramIndex++, limit);
            ps.setInt(paramIndex++, start);

            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                sessions.add(mapResultSetToSession(rs));
            }
        }

        return sessions;
    }

    /**
     * 根据 session ID 查询单个对局
     */
    public static SessionRecord findById(UUID sessionId) throws SQLException {
        String sql = "SELECT * FROM sessions WHERE session_id = ?";

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return mapResultSetToSession(rs);
            }
        }
        return null;
    }

    /**
     * 统计用户参与的对局总数
     */
    public static int countSessionsByUser(UUID userId, String opponentUsername) throws SQLException {
        StringBuilder sqlBuilder = new StringBuilder();
        sqlBuilder.append("""
            SELECT COUNT(*) FROM sessions s
            WHERE (s.red_player_id = ? OR s.black_player_id = ?)
            """);

        if (opponentUsername != null && !opponentUsername.isBlank()) {
            sqlBuilder.append("""
                AND (
                    (s.red_player_id = ? AND s.black_player_id = (SELECT user_id FROM users WHERE username = ?))
                    OR
                    (s.black_player_id = ? AND s.red_player_id = (SELECT user_id FROM users WHERE username = ?))
                )
                """);
        }

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sqlBuilder.toString())) {
            
            int paramIndex = 1;
            ps.setObject(paramIndex++, userId);
            ps.setObject(paramIndex++, userId);

            if (opponentUsername != null && !opponentUsername.isBlank()) {
                ps.setObject(paramIndex++, userId);
                ps.setString(paramIndex++, opponentUsername);
                ps.setObject(paramIndex++, userId);
                ps.setString(paramIndex++, opponentUsername);
            }

            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return rs.getInt(1);
            }
        }
        return 0;
    }

    /**
     * 将 ResultSet 映射为 SessionRecord
     */
    private static SessionRecord mapResultSetToSession(ResultSet rs) throws SQLException {
        SessionRecord session = new SessionRecord();
        session.sessionId = (UUID) rs.getObject("session_id");
        session.redPlayerId = (UUID) rs.getObject("red_player_id");
        session.blackPlayerId = (UUID) rs.getObject("black_player_id");
        session.currentSide = rs.getString("current_side");
        session.fenCode = rs.getString("fen_code");
        session.status = rs.getString("status");
        session.createdAt = rs.getTimestamp("created_at");
        session.endedAt = rs.getTimestamp("ended_at");
        return session;
    }
}
