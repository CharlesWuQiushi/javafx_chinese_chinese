package server;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import core.FENCode;

/**
 * 待确认的 Session 请求
 * 在双方都准备好之前暂存创建信息
 */
public class PendingSession {
    
    // 待确认的 Session 映射：Session ID -> PendingSession
    private static final Map<UUID, PendingSession> pendingSessions = new ConcurrentHashMap<>();
    
    // 用户名 -> 待确认的 Session ID（用于查找对某用户的邀请）
    private static final Map<String, UUID> invitations = new ConcurrentHashMap<>();

    public final UUID sessionId;
    public final UUID creatorId;
    public final String creatorUsername;
    public final String targetUsername;
    public final boolean creatorIsRed;  // 创建者是否为红方
    public final FENCode initialLayout;
    public final boolean isTimed;
    public final int durationPerSide;   // 每方时间（秒）
    
    public boolean creatorReady = false;
    public boolean targetReady = false;
    public UUID targetId = null;

    public PendingSession(UUID creatorId, String creatorUsername, String targetUsername,
                          boolean creatorIsRed, FENCode initialLayout, 
                          boolean isTimed, int durationPerSide) {
        this.sessionId = UUID.randomUUID();
        this.creatorId = creatorId;
        this.creatorUsername = creatorUsername;
        this.targetUsername = targetUsername;
        this.creatorIsRed = creatorIsRed;
        this.initialLayout = initialLayout != null ? initialLayout : FENCode.INITIAL_CODE;
        this.isTimed = isTimed;
        this.durationPerSide = durationPerSide;
    }

    /**
     * 创建并注册一个待确认的 Session
     */
    public static PendingSession create(UUID creatorId, String creatorUsername, String targetUsername,
                                        boolean creatorIsRed, FENCode initialLayout,
                                        boolean isTimed, int durationPerSide) {
        // 检查是否已有对该用户的邀请
        UUID existingInvite = invitations.get(targetUsername);
        if (existingInvite != null) {
            // 移除旧邀请
            pendingSessions.remove(existingInvite);
        }
        
        PendingSession pending = new PendingSession(
            creatorId, creatorUsername, targetUsername,
            creatorIsRed, initialLayout, isTimed, durationPerSide
        );
        
        pendingSessions.put(pending.sessionId, pending);
        invitations.put(targetUsername, pending.sessionId);
        
        return pending;
    }

    /**
     * 根据 Session ID 获取
     */
    public static PendingSession get(UUID sessionId) {
        return pendingSessions.get(sessionId);
    }

    /**
     * 根据目标用户名查找邀请
     */
    public static PendingSession findByTargetUsername(String username) {
        UUID sessionId = invitations.get(username);
        if (sessionId != null) {
            return pendingSessions.get(sessionId);
        }
        return null;
    }

    /**
     * 移除待确认的 Session
     */
    public static void remove(UUID sessionId) {
        PendingSession pending = pendingSessions.remove(sessionId);
        if (pending != null) {
            invitations.remove(pending.targetUsername);
        }
    }

    /**
     * 检查双方是否都已准备
     */
    public boolean bothReady() {
        return creatorReady && targetReady;
    }

    /**
     * 获取红方玩家 ID
     */
    public UUID getRedPlayerId() {
        return creatorIsRed ? creatorId : targetId;
    }

    /**
     * 获取黑方玩家 ID
     */
    public UUID getBlackPlayerId() {
        return creatorIsRed ? targetId : creatorId;
    }
}
