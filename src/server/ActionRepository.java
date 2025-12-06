package server;

import session.*;
import core.MoveOnBoardNotated;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ActionRepository {

    public enum ActionType {
        INIT,
        MOVE,
        UNDO,
        DRAW_REQUEST,
        DRAW_REPLY,
        RESIGN,
        TIMEOUT
    }

    public static void save(UUID sessionId, Action action, int actionNumber) throws SQLException {
        if (action instanceof DoInitialization init) {
            saveInit(sessionId, init, actionNumber);
        } else if (action instanceof DoMove move) {
            saveMove(sessionId, move, actionNumber);
        } else if (action instanceof DoUndo undo) {
            saveUndo(sessionId, undo, actionNumber);
        } else if (action instanceof DoDrawRequest drawReq) {
            saveDrawRequest(sessionId, drawReq, actionNumber);
        } else if (action instanceof DoDrawReply drawReply) {
            saveDrawReply(sessionId, drawReply, actionNumber);
        } else if (action instanceof DoResign resign) {
            saveResign(sessionId, resign, actionNumber);
        }
    }

    private static void saveResign(UUID sessionId, DoResign resign, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type)
            VALUES (?, ?, ?, ?)
            """;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, resign.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.RESIGN.name());
            ps.executeUpdate();
        }
    }

    private static void saveInit(UUID sessionId, DoInitialization init, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type, fen_code)
            VALUES (?, ?, ?, ?, ?)
            """;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, init.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.INIT.name());
            ps.setString(5, init.getInitialLayout() != null ? init.getInitialLayout().toString() : null);
            ps.executeUpdate();
        }
    }

    private static void saveMove(UUID sessionId, DoMove move, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type,
                from_x, from_y, to_x, to_y, notation_chn, notation_eng)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, move.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.MOVE.name());
            
            MoveOnBoardNotated m = move.getMove();
            ps.setInt(5, m.from.getX());
            ps.setInt(6, m.from.getY());
            ps.setInt(7, m.to.getX());
            ps.setInt(8, m.to.getY());
            ps.setString(9, m.getNotationChn());
            ps.setString(10, m.getNotationEng());
            ps.executeUpdate();
        }
    }

    private static void saveUndo(UUID sessionId, DoUndo undo, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type)
            VALUES (?, ?, ?, ?)
            """;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, undo.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.UNDO.name());
            ps.executeUpdate();
        }
    }

    private static void saveDrawRequest(UUID sessionId, DoDrawRequest drawReq, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type)
            VALUES (?, ?, ?, ?)
            """;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, drawReq.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.DRAW_REQUEST.name());
            ps.executeUpdate();
        }
    }

    private static void saveDrawReply(UUID sessionId, DoDrawReply drawReply, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type, accepted)
            VALUES (?, ?, ?, ?, ?)
            """;
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, drawReply.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.DRAW_REPLY.name());
            ps.setBoolean(5, drawReply.isAccepted());
            ps.executeUpdate();
        }
    }

    public static List<ActionRecord> findBySession(UUID sessionId) throws SQLException {
        String sql = """
            SELECT * FROM actions 
            WHERE session_id = ? 
            ORDER BY action_number ASC
            """;
        List<ActionRecord> actions = new ArrayList<>();
        
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                actions.add(mapResultSetToRecord(rs));
            }
        }
        return actions;
    }

    public static List<ActionRecord> findBySessionAndType(UUID sessionId, ActionType type) throws SQLException {
        String sql = """
            SELECT * FROM actions 
            WHERE session_id = ? AND action_type = ?
            ORDER BY action_number ASC
            """;
        List<ActionRecord> actions = new ArrayList<>();
        
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setString(2, type.name());
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                actions.add(mapResultSetToRecord(rs));
            }
        }
        return actions;
    }

    /**
     * 获取下一个 action number（已废弃，使用 saveWithAutoNumber 代替）
     * 
     * ⚠️ 警告：此方法存在竞态条件！
     * 两个线程可能获取相同的 action_number。
     * 请使用 saveWithAutoNumber() 进行原子操作。
     */
    @Deprecated
    public static int getNextActionNumber(UUID sessionId) throws SQLException {
        String sql = "SELECT COALESCE(MAX(action_number), 0) + 1 FROM actions WHERE session_id = ?";
        
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return rs.getInt(1);
            }
        }
        return 1;
    }

    /**
     * 原子性保存 action（自动分配 action_number，线程安全）
     * 使用数据库级别的锁确保 action_number 唯一
     */
    public static int saveWithAutoNumber(UUID sessionId, Action action) throws SQLException {
        Connection conn = DatabaseManager.getConnection();
        boolean originalAutoCommit = conn.getAutoCommit();
        
        try {
            conn.setAutoCommit(false);
            
            // 使用 FOR UPDATE 锁定该 session 的所有 action 行
            // 这确保同一 session 的 action 按序列化顺序插入
            String lockSql = """
                SELECT COALESCE(MAX(action_number), 0) + 1 
                FROM actions 
                WHERE session_id = ?
                FOR UPDATE
                """;
            
            int actionNumber;
            try (PreparedStatement ps = conn.prepareStatement(lockSql)) {
                ps.setObject(1, sessionId);
                ResultSet rs = ps.executeQuery();
                actionNumber = rs.next() ? rs.getInt(1) : 1;
            }
            
            // 插入 action
            saveInternal(conn, sessionId, action, actionNumber);
            
            conn.commit();
            return actionNumber;
            
        } catch (SQLException e) {
            conn.rollback();
            throw e;
        } finally {
            conn.setAutoCommit(originalAutoCommit);
        }
    }

    /**
     * 内部保存方法（使用指定连接，不管理事务）
     */
    private static void saveInternal(Connection conn, UUID sessionId, Action action, int actionNumber) throws SQLException {
        if (action instanceof DoInitialization init) {
            saveInitInternal(conn, sessionId, init, actionNumber);
        } else if (action instanceof DoMove move) {
            saveMoveInternal(conn, sessionId, move, actionNumber);
        } else if (action instanceof DoUndo undo) {
            saveUndoInternal(conn, sessionId, undo, actionNumber);
        } else if (action instanceof DoDrawRequest drawReq) {
            saveDrawRequestInternal(conn, sessionId, drawReq, actionNumber);
        } else if (action instanceof DoDrawReply drawReply) {
            saveDrawReplyInternal(conn, sessionId, drawReply, actionNumber);
        } else if (action instanceof DoResign resign) {
            saveResignInternal(conn, sessionId, resign, actionNumber);
        }
    }

    private static void saveInitInternal(Connection conn, UUID sessionId, DoInitialization init, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type, fen_code)
            VALUES (?, ?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, init.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.INIT.name());
            ps.setString(5, init.getInitialLayout().toString());
            ps.executeUpdate();
        }
    }

    private static void saveMoveInternal(Connection conn, UUID sessionId, DoMove move, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type, 
                                 from_x, from_y, to_x, to_y, notation_chn, notation_eng)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;
        MoveOnBoardNotated m = move.getMove();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, move.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.MOVE.name());
            ps.setInt(5, m.from.getX());
            ps.setInt(6, m.from.getY());
            ps.setInt(7, m.to.getX());
            ps.setInt(8, m.to.getY());
            ps.setString(9, m.getNotationChn());
            ps.setString(10, m.getNotationEng());
            ps.executeUpdate();
        }
    }

    private static void saveUndoInternal(Connection conn, UUID sessionId, DoUndo undo, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type)
            VALUES (?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, undo.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.UNDO.name());
            ps.executeUpdate();
        }
    }

    private static void saveDrawRequestInternal(Connection conn, UUID sessionId, DoDrawRequest drawReq, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type)
            VALUES (?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, drawReq.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.DRAW_REQUEST.name());
            ps.executeUpdate();
        }
    }

    private static void saveDrawReplyInternal(Connection conn, UUID sessionId, DoDrawReply drawReply, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type, accepted)
            VALUES (?, ?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, drawReply.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.DRAW_REPLY.name());
            ps.setBoolean(5, drawReply.isAccepted());
            ps.executeUpdate();
        }
    }

    private static void saveResignInternal(Connection conn, UUID sessionId, DoResign resign, int actionNumber) throws SQLException {
        String sql = """
            INSERT INTO actions (session_id, player_id, action_number, action_type)
            VALUES (?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, sessionId);
            ps.setObject(2, resign.getPlayerID());
            ps.setInt(3, actionNumber);
            ps.setString(4, ActionType.RESIGN.name());
            ps.executeUpdate();
        }
    }

    private static ActionRecord mapResultSetToRecord(ResultSet rs) throws SQLException {
        ActionRecord record = new ActionRecord();
        record.actionId = rs.getInt("action_id");
        record.sessionId = (UUID) rs.getObject("session_id");
        record.playerId = (UUID) rs.getObject("player_id");
        record.actionNumber = rs.getInt("action_number");
        record.actionType = ActionType.valueOf(rs.getString("action_type"));
        record.fromX = rs.getObject("from_x") != null ? rs.getInt("from_x") : null;
        record.fromY = rs.getObject("from_y") != null ? rs.getInt("from_y") : null;
        record.toX = rs.getObject("to_x") != null ? rs.getInt("to_x") : null;
        record.toY = rs.getObject("to_y") != null ? rs.getInt("to_y") : null;
        record.notationChn = rs.getString("notation_chn");
        record.notationEng = rs.getString("notation_eng");
        record.fenCode = rs.getString("fen_code");
        record.accepted = rs.getObject("accepted") != null ? rs.getBoolean("accepted") : null;
        record.timestamp = rs.getTimestamp("timestamp");
        return record;
    }

    public static class ActionRecord {
        public int actionId;
        public UUID sessionId;
        public UUID playerId;
        public int actionNumber;
        public ActionType actionType;
        public Integer fromX, fromY, toX, toY;
        public String notationChn, notationEng;
        public String fenCode;
        public Boolean accepted;
        public Timestamp timestamp;

        @Override
        public String toString() {
            return String.format("[%d] %s by %s", actionNumber, actionType, playerId);
        }
    }
}
