package server;

import session.Session;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GameSessionManager {
    
    private static final Map<UUID, Session> activeSessions = new ConcurrentHashMap<>();
    // userId -> sessionId 映射，快速查找用户参与的进行中对局
    private static final Map<UUID, UUID> userToSession = new ConcurrentHashMap<>();

    public static void registerSession(Session session) {
        activeSessions.put(session.getSessionID(), session);
        // 记录双方玩家的 session 映射
        userToSession.put(session.getRedPlayerID(), session.getSessionID());
        userToSession.put(session.getBlackPlayerID(), session.getSessionID());
    }

    public static Session getSession(UUID sessionId) {
        return activeSessions.get(sessionId);
    }

    public static Session removeSession(UUID sessionId) {
        Session session = activeSessions.remove(sessionId);
        if (session != null) {
            userToSession.remove(session.getRedPlayerID(), sessionId);
            userToSession.remove(session.getBlackPlayerID(), sessionId);
        }
        return session;
    }

    public static boolean hasSession(UUID sessionId) {
        return activeSessions.containsKey(sessionId);
    }

    public static int getActiveSessionCount() {
        return activeSessions.size();
    }

    /** 获取用户当前参与的进行中对局（如果有） */
    public static Session getSessionByUser(UUID userId) {
        UUID sessionId = userToSession.get(userId);
        if (sessionId != null) {
            return activeSessions.get(sessionId);
        }
        return null;
    }

    /** 检查用户是否在进行中的对局 */
    public static boolean isUserInGame(UUID userId) {
        return userToSession.containsKey(userId);
    }
}
