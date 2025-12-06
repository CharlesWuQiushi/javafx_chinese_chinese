package server;

import session.Session;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

public class GameSessionManager {
    
    private static final Map<UUID, Session> activeSessions = new ConcurrentHashMap<>();
    // userId -> sessionId 映射，快速查找用户参与的进行中对局
    private static final Map<UUID, UUID> userToSession = new ConcurrentHashMap<>();
    
    // 保护 register/remove 操作的原子性
    private static final ReentrantLock lock = new ReentrantLock();

    public static void registerSession(Session session) {
        lock.lock();
        try {
            activeSessions.put(session.getSessionID(), session);
            // 记录双方玩家的 session 映射
            userToSession.put(session.getRedPlayerID(), session.getSessionID());
            userToSession.put(session.getBlackPlayerID(), session.getSessionID());
        } finally {
            lock.unlock();
        }
    }

    public static Session getSession(UUID sessionId) {
        return activeSessions.get(sessionId);
    }

    public static Session removeSession(UUID sessionId) {
        lock.lock();
        try {
            Session session = activeSessions.remove(sessionId);
            if (session != null) {
                userToSession.remove(session.getRedPlayerID(), sessionId);
                userToSession.remove(session.getBlackPlayerID(), sessionId);
            }
            return session;
        } finally {
            lock.unlock();
        }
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
