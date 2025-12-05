package session;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import core.Board;


public class SessionManager {
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    public static Session createSession(UUID redPlayer, UUID blackPlayer) {
        Session s = new Session(redPlayer, blackPlayer, Board.INITIAL_CODE, false, 0);
        SESSIONS.put(s.getSessionID(), s);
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
        return playerId.equals(s.getRedPlayerID()) || playerId.equals(s.getBlackPlayerID());
    }
}
