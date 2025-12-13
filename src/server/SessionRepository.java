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
                    createdAt != null ? createdAt.toString() : "null");
        }
    }
    public static record SessionsPage(List<SessionRecord> sessions, int total) {}

    public static SessionsPage findSessionsByUser(UUID userId,
            String opponentUsername, int start, int end)
            throws SQLException {

        int limit = Math.min(end - start + 1, MAX_SESSION_PER_QUERY);
        if (limit <= 0) {
            return new SessionsPage(new ArrayList<>(), 0);
        }

        StringBuilder whereBuilder = new StringBuilder();
        whereBuilder.append("(s.red_player_id = ? OR s.black_player_id = ?)");

        if (opponentUsername != null && !opponentUsername.isBlank()) {
            whereBuilder.append(" AND ((s.red_player_id = ? AND s.black_player_id = (SELECT user_id FROM users WHERE username = ?)) OR (s.black_player_id = ? AND s.red_player_id = (SELECT user_id FROM users WHERE username = ?)))");
        }

        String countSql = "SELECT COUNT(*) FROM sessions s WHERE " + whereBuilder;
        String pageSql = "SELECT s.* FROM sessions s WHERE " + whereBuilder + " ORDER BY s.created_at DESC LIMIT ? OFFSET ?";

        List<SessionRecord> sessions = new ArrayList<>();
        int total = 0;

        try (Connection conn = DatabaseManager.getConnection()) {
            // total count
            try (PreparedStatement cps = conn.prepareStatement(countSql)) {
                int idx = 1;
                cps.setObject(idx++, userId);
                cps.setObject(idx++, userId);
                if (opponentUsername != null && !opponentUsername.isBlank()) {
                    cps.setObject(idx++, userId);
                    cps.setString(idx++, opponentUsername);
                    cps.setObject(idx++, userId);
                    cps.setString(idx++, opponentUsername);
                }
                ResultSet crs = cps.executeQuery();
                if (crs.next()) total = crs.getInt(1);
            }

            // this page
            try (PreparedStatement ps = conn.prepareStatement(pageSql)) {
                int idx = 1;
                ps.setObject(idx++, userId);
                ps.setObject(idx++, userId);
                if (opponentUsername != null && !opponentUsername.isBlank()) {
                    ps.setObject(idx++, userId);
                    ps.setString(idx++, opponentUsername);
                    ps.setObject(idx++, userId);
                    ps.setString(idx++, opponentUsername);
                }
                ps.setInt(idx++, limit);
                ps.setInt(idx++, start);

                ResultSet rs = ps.executeQuery();
                while (rs.next()) sessions.add(mapResultSetToSession(rs));
            }
        }

        return new SessionsPage(sessions, total);
    }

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
