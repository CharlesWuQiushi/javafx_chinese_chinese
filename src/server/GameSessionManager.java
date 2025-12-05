package server;

import session.Session;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 游戏对局管理器（服务器端）
 * 管理活跃的对局
 */
public class GameSessionManager {
    
    private static final Map<UUID, Session> activeSessions = new ConcurrentHashMap<>();

    /**
     * 注册对局
     */
    public static void registerSession(Session session) {
        activeSessions.put(session.getSessionID(), session);
    }

    /**
     * 获取对局
     */
    public static Session getSession(UUID sessionId) {
        return activeSessions.get(sessionId);
    }

    /**
     * 移除对局
     */
    public static Session removeSession(UUID sessionId) {
        return activeSessions.remove(sessionId);
    }

    /**
     * 检查对局是否存在
     */
    public static boolean hasSession(UUID sessionId) {
        return activeSessions.containsKey(sessionId);
    }

    /**
     * 获取活跃对局数量
     */
    public static int getActiveSessionCount() {
        return activeSessions.size();
    }
}
