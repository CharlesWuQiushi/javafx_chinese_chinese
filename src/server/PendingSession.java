package server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import core.FENCode;

/**
 * 待确认的 Session 请求
 * 在双方都准备好之前暂存创建信息
 */
public class PendingSession {

    // sessionId -> PendingSession
    private static final Map<UUID, PendingSession> pendingSessions = new ConcurrentHashMap<>();
    // targetUsername -> Set<sessionId> (一个用户可以收到多个邀请)
    private static final Map<String, Set<UUID>> invitationsToTarget = new ConcurrentHashMap<>();
    // creatorId -> Set<sessionId> (一个用户可以发出多个邀请)
    private static final Map<UUID, Set<UUID>> invitationsByCreator = new ConcurrentHashMap<>();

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

    public static PendingSession create(UUID creatorId, String creatorUsername, String targetUsername,
                                        boolean creatorIsRed, FENCode initialLayout,
                                        boolean isTimed, int durationPerSide) {
        PendingSession pending = new PendingSession(
            creatorId, creatorUsername, targetUsername,
            creatorIsRed, initialLayout, isTimed, durationPerSide
        );
        
        pendingSessions.put(pending.sessionId, pending);
        
        // 记录 target 收到的邀请
        invitationsToTarget.computeIfAbsent(targetUsername, k -> ConcurrentHashMap.newKeySet())
            .add(pending.sessionId);
        
        // 记录 creator 发出的邀请
        invitationsByCreator.computeIfAbsent(creatorId, k -> ConcurrentHashMap.newKeySet())
            .add(pending.sessionId);
        
        return pending;
    }

    public static PendingSession get(UUID sessionId) {
        return pendingSessions.get(sessionId);
    }

    /** 获取用户收到的所有邀请 */
    public static List<PendingSession> findAllByTargetUsername(String username) {
        Set<UUID> sessionIds = invitationsToTarget.get(username);
        if (sessionIds == null || sessionIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<PendingSession> result = new ArrayList<>();
        for (UUID id : sessionIds) {
            PendingSession p = pendingSessions.get(id);
            if (p != null) result.add(p);
        }
        return result;
    }

    /** 获取用户发出的所有邀请 */
    public static List<PendingSession> findAllByCreatorId(UUID creatorId) {
        Set<UUID> sessionIds = invitationsByCreator.get(creatorId);
        if (sessionIds == null || sessionIds.isEmpty()) {
            return new ArrayList<>();
        }
        List<PendingSession> result = new ArrayList<>();
        for (UUID id : sessionIds) {
            PendingSession p = pendingSessions.get(id);
            if (p != null) result.add(p);
        }
        return result;
    }

    /** 获取与用户相关的所有 pending sessions（包括发出和收到的） */
    public static List<PendingSession> findAllByUser(UUID userId, String username) {
        List<PendingSession> result = new ArrayList<>();
        // 发出的邀请
        result.addAll(findAllByCreatorId(userId));
        // 收到的邀请
        result.addAll(findAllByTargetUsername(username));
        return result;
    }

    public static void remove(UUID sessionId) {
        PendingSession pending = pendingSessions.remove(sessionId);
        if (pending != null) {
            // 从 target 索引中移除
            Set<UUID> targetSet = invitationsToTarget.get(pending.targetUsername);
            if (targetSet != null) {
                targetSet.remove(sessionId);
                if (targetSet.isEmpty()) {
                    invitationsToTarget.remove(pending.targetUsername);
                }
            }
            // 从 creator 索引中移除
            Set<UUID> creatorSet = invitationsByCreator.get(pending.creatorId);
            if (creatorSet != null) {
                creatorSet.remove(sessionId);
                if (creatorSet.isEmpty()) {
                    invitationsByCreator.remove(pending.creatorId);
                }
            }
        }
    }

    /** 取消用户收到的所有邀请（除了指定的 exceptSessionId），返回被取消的邀请列表 */
    public static List<PendingSession> cancelAllInvitesTo(String targetUsername, UUID exceptSessionId) {
        List<PendingSession> cancelled = new ArrayList<>();
        Set<UUID> sessionIds = invitationsToTarget.get(targetUsername);
        if (sessionIds != null) {
            for (UUID id : new ArrayList<>(sessionIds)) { // 复制以避免并发修改
                if (!id.equals(exceptSessionId)) {
                    PendingSession p = get(id);
                    if (p != null) {
                        cancelled.add(p);
                        remove(id);
                    }
                }
            }
        }
        return cancelled;
    }

    public boolean bothReady() {
        return creatorReady && targetReady;
    }

    public UUID getRedPlayerId() {
        return creatorIsRed ? creatorId : targetId;
    }
    public UUID getBlackPlayerId() {
        return creatorIsRed ? targetId : creatorId;
    }
}
