package server;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class SessionRepository {

    public static final int MAX_SESSION_PER_QUERY = 50;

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

    public static List<SessionRecord> findSessionsByUser(
            UUID userId, 
            String opponentUsername, 
            int start, 
            int end) throws SQLException {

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
            while (rs.next())
                sessions.add(mapResultSetToSession(rs));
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
     * 更新 session 状态（对局结束时调用）
     * @param sessionId session ID
     * @param status 状态：RED_WIN, BLACK_WIN, DRAW
     * @param fenCode 最终棋盘 FEN
     * @param currentSide 当前行棋方
     */
    public static void updateSessionStatus(UUID sessionId, String status, 
            String fenCode, String currentSide) throws SQLException {
        String sql = """
            UPDATE sessions 
            SET status = ?, fen_code = ?, current_side = ?, ended_at = NOW()
            WHERE session_id = ?
            """;

        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, fenCode);
            ps.setString(3, currentSide);
            ps.setObject(4, sessionId);
            ps.executeUpdate();
        }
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
