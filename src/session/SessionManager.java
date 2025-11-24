package session;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import core.Board;

/**
 * 简单的 Session 管理器。负责创建、查找和验证 session。
 */
public class SessionManager {
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    public static Session createSession(UUID redPlayer, UUID blackPlayer) {
        Session s = new Session();
        s.sessionID = UUID.randomUUID();
        s.redPlayer = redPlayer;
        s.blackPlayer = blackPlayer;
        s.status = Status.ONGOING;
        s.history = new java.util.ArrayList<>();
        // 初始棋盘
        Board board = new Board();
        board.init();
        s.history.add(board);
        SESSIONS.put(s.sessionID, s);
        return s;
    }

    public static Session getSession(UUID id) {
        return SESSIONS.get(id);
    }

    public static boolean removeSession(UUID id) {
        return SESSIONS.remove(id) != null;
    }

    public static boolean isPlayerInSession(Session s, UUID playerId) {
        if (s == null || playerId == null) return false;
        return playerId.equals(s.getRedPlayer()) || playerId.equals(s.getBlackPlayer());
    }
}
