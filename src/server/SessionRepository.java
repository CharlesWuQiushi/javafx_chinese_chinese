package server;

import static server.JsonHelpers.mapper;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;

public class SessionRepository {

    public static final int MAX_SESSION_PER_QUERY = 50;

    public static class SessionRecord {
        public UUID sessionId;
        public UUID redPlayerId;
        public UUID blackPlayerId;
        public String redPlayerName;
        public String blackPlayerName;
        public String currentSide;
        public String fenCode;
        public String status;
        public Timestamp createdAt;
        public Timestamp endedAt;

        public ObjectNode toJsonNode() {
            ObjectNode node = mapper.createObjectNode()
                    .put("session_id", sessionId.toString())
                    .put("red_player_id", redPlayerId != null ? redPlayerId.toString() : null)
                    .put("red_player_name", redPlayerName)
                    .put("black_player_id", blackPlayerId != null ? blackPlayerId.toString() : null)
                    .put("black_player_name", blackPlayerName)
                    .put("current_side", currentSide)
                    .put("fen_code", fenCode)
                    .put("status", status)
                    .put("created_at", createdAt != null ? createdAt.toString() : null)
                    .put("ended_at", endedAt != null ? endedAt.toString() : null);
            return node;
        }
    }

    public static record SessionsPage(List<SessionRecord> sessions, int total) {
    }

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
            whereBuilder.append(
                    " AND ((s.red_player_id = ? AND s.black_player_id = (SELECT user_id FROM users WHERE username = ?)) OR (s.black_player_id = ? AND s.red_player_id = (SELECT user_id FROM users WHERE username = ?)))");
        }

        String countSql = "SELECT COUNT(*) FROM sessions s WHERE " + whereBuilder;
        String pageSql = "SELECT s.* FROM sessions s WHERE " + whereBuilder
                + " ORDER BY s.created_at DESC LIMIT ? OFFSET ?";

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
                if (crs.next())
                    total = crs.getInt(1);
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
                while (rs.next())
                    sessions.add(mapResultSetToSession(rs));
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

    public static void createSession(session.Session session) throws SQLException {
        String sql = """
                INSERT INTO sessions (session_id, red_player_id, black_player_id, red_player_name, black_player_name, current_side, fen_code, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection conn = DatabaseManager.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, session.getSessionID());
            ps.setObject(2, session.getRedPlayerID());
            ps.setObject(3, session.getBlackPlayerID());
            ps.setString(4, session.getRedPlayerName() != null ? session.getRedPlayerName() : null);
            ps.setString(5, session.getBlackPlayerName() != null ? session.getBlackPlayerName() : null);
            ps.setString(6, session.getCurrentSide().name());
            ps.setString(7, session.getBoard().getFENCode().toString());
            ps.setString(8, "ONGOING");
            ps.executeUpdate();
        }
    }

    private static SessionRecord mapResultSetToSession(ResultSet rs) throws SQLException {
        SessionRecord session = new SessionRecord();
        session.sessionId = (UUID) rs.getObject("session_id");
        session.redPlayerId = (UUID) rs.getObject("red_player_id");
        session.redPlayerName = rs.getString("red_player_name");
        session.blackPlayerId = (UUID) rs.getObject("black_player_id");
        session.blackPlayerName = rs.getString("black_player_name");
        session.currentSide = rs.getString("current_side");
        session.fenCode = rs.getString("fen_code");
        session.status = rs.getString("status");
        session.createdAt = rs.getTimestamp("created_at");
        session.endedAt = rs.getTimestamp("ended_at");
        return session;
    }
}
