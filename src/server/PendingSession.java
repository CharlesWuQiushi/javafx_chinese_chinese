package server;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.atomic.AtomicReference;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import core.FENCode;
import core.Side;
import io.netty.util.internal.ConcurrentSet;
import session.Session;

import static server.JsonHelpers.*;

public class PendingSession {

    private static final Map<UUID, PendingSession> pendingSessions = new ConcurrentHashMap<>();
    private static final Map<UUID, Set<PendingSession>> invitationsToTarget = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingSession> sessionByCreator = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingSession> sessionByTarget = new ConcurrentHashMap<>();

    protected final UUID sessionId;
    protected final UUID creatorId;
    protected final String creatorUsername;
    protected final Side creatorSide;
    protected final FENCode initialLayout;
    protected final boolean isTimed;
    protected final int durationPerSide;   // 每方时间（秒）
    protected final int durationPerMove;   // 每步时间（秒）
    protected final boolean isRedFirst;    // 红方先手（默认 true）
    
    protected UUID targetId;
    protected String targetUsername;
    protected Set<UUID> invitedTargetIds;

    protected boolean creatorReady = false;
    protected boolean targetReady = false;

    private PendingSession(UUID creatorId, String creatorUsername,
                        Side creatorSide, FENCode initialLayout, 
                        boolean isTimed, int durationPerSide, int durationPerMove,
                        boolean isRedFirst) {
        this.sessionId = UUID.randomUUID();
        this.creatorId = creatorId;
        this.creatorUsername = creatorUsername;
        this.targetId = null;
        this.targetUsername = null;
        this.creatorSide = creatorSide;
        // 根据 isRedFirst 选择正确的初始 FEN 代码
        if (initialLayout != null) {
            this.initialLayout = initialLayout;
        } else {
            this.initialLayout = isRedFirst ? FENCode.INITIAL_CODE : FENCode.INITIAL_CODE_BLACK_FIRST;
        }
        this.isTimed = isTimed;
        this.durationPerSide = durationPerSide;
        this.durationPerMove = durationPerMove;
        this.isRedFirst = isRedFirst;
        this.invitedTargetIds = ConcurrentHashMap.newKeySet();
    }

    public static PendingSession create(UUID creatorId, String creatorUsername,
                                        Side creatorSide, FENCode initialLayout,
                                        boolean isTimed, int durationPerSide, int durationPerMove,
                                        boolean isRedFirst) {
        PendingSession pending = sessionByCreator.get(creatorId);
        if (pending != null) return null;
        pending = new PendingSession(creatorId, creatorUsername, creatorSide,
                initialLayout, isTimed, durationPerSide, durationPerMove, isRedFirst);
        sessionByCreator.put(creatorId, pending);
        pendingSessions.put(pending.sessionId, pending);
        return pending;
    }

    /* Operations */

    public static PendingSession invite (UUID creatorId, UUID targetId, UUID sessionId) {
        PendingSession pending = pendingSessions.get(sessionId);
        if (pending == null) return null;
        synchronized (pending) {
            if (!pending.creatorId.equals(creatorId)) return null;
            pending.invitedTargetIds.add(targetId);
            invitationsToTarget.computeIfAbsent(targetId,
                k -> ConcurrentHashMap.newKeySet()).add(pending);
            return pending;
        }
    }

    public static PendingSession decline (UUID targetId, UUID sessionId) {
        PendingSession pending = pendingSessions.get(sessionId);
        if (pending == null) return null;
        synchronized (pending) {
            pending.invitedTargetIds.remove(targetId);
            var invitations = invitationsToTarget.get(targetId);
            if (invitations != null)
                invitations.remove (pending);
        }
        return pending;
    }

    public static List<PendingSession> join (UUID targetId, String targetUsername, UUID sessionId) {
        if (sessionByTarget.containsKey(targetId)) return null;
        PendingSession pending = pendingSessions.get(sessionId);
        if (pending == null) return null;
        synchronized (pending) {
            if (pending.targetId != null) return null;
            pending.targetId = targetId;
            pending.targetUsername = targetUsername;

            sessionByTarget.put(targetId, pending);
            removeInvitationsFromList(pending);

            var invitations = invitationsToTarget.remove(targetId);
            var declined = new ArrayList<>(invitations == null ? List.of() : invitations);
            for (PendingSession p : declined)
                p.invitedTargetIds.remove(targetId);
            return declined;
        }
    }
    
    public static PendingSession abandon(UUID creatorId, UUID sessionId) {
        PendingSession pending = pendingSessions.get(sessionId);
        if (pending == null) return null;
        
        synchronized (pending) {
            if (!pending.creatorId.equals(creatorId)) return null;
            pendingSessions.remove(sessionId);
            sessionByCreator.remove(pending.creatorId);
            if (pending.targetId != null) {
                sessionByTarget.remove(pending.targetId);
            }
            removeInvitationsFromList(pending);
            
            return pending;
        }
    }

    public static boolean quit (UUID targetId, UUID sessionId) {
        PendingSession pending = pendingSessions.get(sessionId);
        if (pending == null) return false;
        synchronized (pending) {
            if (!targetId.equals(pending.targetId)) return false;
            pending.targetId = null;
            pending.targetUsername = null;
            pending.targetReady = false;
            pending.creatorReady = false;
        }
        sessionByTarget.remove(targetId);
        return true;
    }

    public static enum ReadyStatus {
        BOTH_READY,
        ONE_READY,
        NONE_READY,
        FAILURE
    };

    public static ReadyStatus setReady(UUID userId, UUID sessionId, boolean ready) {
        PendingSession pending = pendingSessions.get(sessionId);
        if (pending == null) return ReadyStatus.FAILURE;
        synchronized (pending) {
            if (userId.equals(pending.creatorId)) {
                pending.creatorReady = ready;
            } else if (userId.equals(pending.targetId)) {
                pending.targetReady = ready;
            } else return ReadyStatus.FAILURE;
        }
        int readyCount = (pending.creatorReady ? 1 : 0) + (pending.targetReady ? 1 : 0);
        return switch (readyCount) {
            case 2 -> ReadyStatus.BOTH_READY;
            case 1 -> ReadyStatus.ONE_READY;
            default -> ReadyStatus.NONE_READY;
        };
    }

    public static Session start (UUID sessionId) throws Exception {
        PendingSession pending = pendingSessions.remove(sessionId);
        if (pending == null) return null;
        synchronized (pending) {
            if (pending.targetId != null)
                sessionByTarget.remove(pending.targetId);
            else return null; // where's the target?
            sessionByCreator.remove(pending.creatorId);
            removeInvitationsFromList(pending);

            Session session = new Session(
                pending.sessionId,
                pending.getRedPlayerId(),
                pending.getBlackPlayerId(),
                pending.getRedPlayerUsername(),
                pending.getBlackPlayerUsername(),
                pending.initialLayout,
                pending.isRedFirst,
                pending.isTimed,
                pending.durationPerSide,
                pending.durationPerMove
            );
            return session;
        }
    }

    /* Queries */

    public static PendingSession get(UUID sessionId) {
        return pendingSessions.get(sessionId);
    }
    public static List<PendingSession> findInvitationsByTargetId(UUID targetId) {
        Set<PendingSession> sessions = invitationsToTarget.get(targetId);
        return new ArrayList<>(sessions != null ? sessions : List.of());
    }
    public static PendingSession findByCreatorId(UUID creatorId) {
        return sessionByCreator.get(creatorId);
    }
    public static PendingSession findByTargetId(UUID targetId) {
        return sessionByTarget.get(targetId);
    }

    /* Getters */

    public UUID getSessionId() { return sessionId; }
    public UUID getCreatorId() { return creatorId; }
    public String getCreatorUsername() { return creatorUsername; }
    public UUID getTargetId() { return targetId; }
    public String getTargetUsername() { return targetUsername; }
    public Set<UUID> getInvitedTargetIds() { return Set.copyOf(invitedTargetIds); }
    public FENCode getInitialLayout() { return initialLayout; }
    public boolean isTimed() { return isTimed; }
    public int getDurationPerSide() { return durationPerSide; }
    public int getDurationPerMove() { return durationPerMove; }
    public Side getCreatorSide() { return creatorSide; }
    public boolean isCreatorRed() { return creatorSide == Side.RED; }
    public boolean isCreatorReady() { return creatorReady; }
    public boolean isTargetReady() { return targetReady; }

    /* Utils */

    private static void removeInvitationsFromList (PendingSession pending) {
        for (UUID targetId : pending.invitedTargetIds) {
            var invitations = invitationsToTarget.get(targetId);
            if (invitations == null) continue;
            synchronized (invitations) {
                invitations.remove(pending);
                if (invitations.isEmpty()) {
                    invitationsToTarget.remove(targetId);
                }
            }
        }
        pending.invitedTargetIds.clear();
    }

    public UUID getRedPlayerId() {
        return creatorSide == Side.RED ? creatorId : targetId;
    }
    public String getRedPlayerUsername() {
        return creatorSide == Side.RED ? creatorUsername : targetUsername;
    }
    public UUID getBlackPlayerId() {
        return creatorSide == Side.RED ? targetId : creatorId;
    }
    public String getBlackPlayerUsername() {
        return creatorSide == Side.RED ? targetUsername : creatorUsername;
    }

    public ObjectNode toJsonNode () {
        ObjectNode node = mapper.createObjectNode();
        synchronized (this) {
            node.put("session_id", sessionId.toString());
            node.put("creator_id", creatorId.toString());
            node.put("creator_username", creatorUsername);
            node.put("creator_side", creatorSide.toString());
            node.put("initial_layout", initialLayout.toString());
            node.put("is_timed", isTimed);
            node.put("duration_per_side", durationPerSide);
            node.put("duration_per_move", durationPerMove);
            node.put("is_red_first", isRedFirst);
            if (targetId != null) {
                node.put("target_id", targetId.toString());
                node.put("target_username", targetUsername);
            } else {
                node.putNull("target_id");
                node.putNull("target_username");
            }
            node.put("creator_ready", creatorReady);
            node.put("target_ready", targetReady);
        }
        return node;
    }
    public String toJsonString () {
        return toJsonNode().toString();
    }
}
