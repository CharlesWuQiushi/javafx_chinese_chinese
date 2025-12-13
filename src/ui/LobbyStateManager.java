package ui;

import client.TcpClient.*;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 大厅状态管理器 - 单例
 * 
 * <p>职责：
 * <ol>
 *   <li>维护 pending / ongoing / invitations 的本地状态</li>
 *   <li>根据服务器事件增量更新状态（无需依赖 ReconnectState）</li>
 *   <li>通过 JavaFX Property 和监听器通知 UI 刷新</li>
 * </ol>
 * 
 * <p>设计原则：
 * <ul>
 *   <li>状态不可变（Immutable Snapshot）：每次更新创建新快照</li>
 *   <li>线程安全：状态变更在 FX 线程发布</li>
 *   <li>单一数据源：所有 UI 从此处读取状态</li>
 * </ul>
 */
public final class LobbyStateManager {

    private static final LobbyStateManager INSTANCE = new LobbyStateManager();

    public static LobbyStateManager getInstance() {
        return INSTANCE;
    }

    // ==================== 状态快照 ====================

    /**
     * 大厅状态的不可变快照
     */
    public record LobbyState(
        PendingSessionInfo pendingSession,    // 我创建/加入的待开始对局（最多一个）
        GameSessionInfo ongoingSession,       // 进行中的对局（最多一个）
        List<PendingSessionInfo> invitations  // 收到的邀请列表
    ) {
        public static final LobbyState EMPTY = new LobbyState(null, null, List.of());

        public boolean hasPending() { return pendingSession != null; }
        public boolean hasOngoing() { return ongoingSession != null; }
        public boolean hasInvitations() { return !invitations.isEmpty(); }
    }

    // ==================== 可观察属性 ====================

    private final SimpleObjectProperty<LobbyState> stateProperty = 
        new SimpleObjectProperty<>(LobbyState.EMPTY);

    public ReadOnlyObjectProperty<LobbyState> stateProperty() {
        return stateProperty;
    }

    public LobbyState getState() {
        return stateProperty.get();
    }

    // ==================== 监听器（额外通知机制）====================

    @FunctionalInterface
    public interface StateChangeListener {
        void onStateChanged(LobbyState newState, ChangeReason reason);
    }

    public enum ChangeReason {
        INITIALIZED,           // 初始化（来自 ReconnectState）
        PENDING_CREATED,       // 创建了 pending session
        PENDING_UPDATED,       // pending session 状态变化（玩家加入/退出/准备）
        PENDING_CANCELLED,     // pending session 取消
        INVITATION_RECEIVED,   // 收到新邀请
        INVITATION_REMOVED,    // 邀请被移除（接受/拒绝/过期）
        GAME_STARTED,          // 对局开始
        GAME_ENDED,            // 对局结束
        GAME_STATE_SYNCED      // 游戏状态同步
    }

    private final List<StateChangeListener> listeners = new CopyOnWriteArrayList<>();

    public void addListener(StateChangeListener listener) {
        listeners.add(listener);
    }

    public void removeListener(StateChangeListener listener) {
        listeners.remove(listener);
    }

    // ==================== 状态更新方法（由 ClientEventListener 调用）====================

    /**
     * 用 ReconnectState 初始化状态（登录/重连时）
     */
    public void initFromReconnectState(ReconnectState state) {
        if (state == null) {
            publish(LobbyState.EMPTY, ChangeReason.INITIALIZED);
            return;
        }
        LobbyState newState = new LobbyState(
            state.pendingSession(),
            state.ongoingSession(),
            state.invitations() != null ? List.copyOf(state.invitations()) : List.of()
        );
        publish(newState, ChangeReason.INITIALIZED);
    }

    /**
     * 创建了 Pending Session
     */
    public void onSessionCreated(PendingSessionInfo session) {
        LobbyState old = getState();
        LobbyState newState = new LobbyState(session, old.ongoingSession(), old.invitations());
        publish(newState, ChangeReason.PENDING_CREATED);
    }

    /**
     * 收到邀请
     */
    public void onInvitationReceived(PendingSessionInfo invitation) {
        LobbyState old = getState();
        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        // 去重
        newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), invitation.sessionId()));
        newInvitations.add(invitation);
        LobbyState newState = new LobbyState(old.pendingSession(), old.ongoingSession(), List.copyOf(newInvitations));
        publish(newState, ChangeReason.INVITATION_RECEIVED);
    }

    /**
     * 邀请被移除（接受/拒绝/过期）
     */
    public void onInvitationRemoved(String sessionId) {
        LobbyState old = getState();
        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), sessionId));
        LobbyState newState = new LobbyState(old.pendingSession(), old.ongoingSession(), List.copyOf(newInvitations));
        publish(newState, ChangeReason.INVITATION_REMOVED);
    }

    /**
     * 玩家加入了 Pending Session
     * 
     * <p>两种情况：
     * <ol>
     *   <li>我是创建者，对方加入 -> 更新 pendingSession 的 target 信息</li>
     *   <li>我是加入者（从 invitations 加入）-> 将 invitation 移到 pendingSession</li>
     * </ol>
     */
    public void onPlayerJoined(String sessionId, String targetId, String targetUsername) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();
        
        // 情况1：我是创建者，对方加入
        if (pending != null && Objects.equals(pending.sessionId(), sessionId)) {
            PendingSessionInfo updated = new PendingSessionInfo(
                pending.sessionId(),
                pending.creatorId(),
                pending.creatorUsername(),
                pending.creatorSide(),
                targetId,
                targetUsername,
                pending.fenCode(),
                pending.isTimed(),
                pending.durationPerSide(),
                pending.durationPerMove(),
                pending.creatorReady(),
                false  // target 刚加入，未准备
            );
            LobbyState newState = new LobbyState(updated, old.ongoingSession(), old.invitations());
            publish(newState, ChangeReason.PENDING_UPDATED);
            return;
        }
        
        // 情况2：我是加入者，从 invitations 移到 pendingSession
        String myId = ui.Main.getCurrentUser() != null ? ui.Main.getCurrentUser().id().toString() : "";
        if (Objects.equals(myId, targetId)) {
            // 找到对应的 invitation
            PendingSessionInfo invitation = old.invitations().stream()
                .filter(inv -> Objects.equals(inv.sessionId(), sessionId))
                .findFirst()
                .orElse(null);
            
            if (invitation != null) {
                // 创建已加入的 pending session
                PendingSessionInfo joinedPending = new PendingSessionInfo(
                    invitation.sessionId(),
                    invitation.creatorId(),
                    invitation.creatorUsername(),
                    invitation.creatorSide(),
                    targetId,
                    targetUsername,
                    invitation.fenCode(),
                    invitation.isTimed(),
                    invitation.durationPerSide(),
                    invitation.durationPerMove(),
                    invitation.creatorReady(),
                    false  // 我刚加入，未准备
                );
                
                // 从 invitations 移除
                List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
                newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), sessionId));
                
                LobbyState newState = new LobbyState(joinedPending, old.ongoingSession(), List.copyOf(newInvitations));
                publish(newState, ChangeReason.PENDING_UPDATED);
            }
        }
    }

    /**
     * 玩家退出了 Pending Session
     */
    public void onPlayerQuit(String sessionId, String userId) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();
        if (pending == null || !Objects.equals(pending.sessionId(), sessionId)) return;

        String myId = ui.Main.getCurrentUser() != null ? ui.Main.getCurrentUser().id().toString() : "";

        // 如果是我退出了，清除 pendingSession
        if (Objects.equals(userId, myId)) {
            LobbyState newState = new LobbyState(null, old.ongoingSession(), old.invitations());
            publish(newState, ChangeReason.PENDING_UPDATED);
            return;
        }

        // 如果是对方退出了（我是创建者），清除 target，并取消准备状态
        PendingSessionInfo updated = new PendingSessionInfo(
            pending.sessionId(),
            pending.creatorId(),
            pending.creatorUsername(),
            pending.creatorSide(),
            null, null,  // target 离开
            pending.fenCode(),
            pending.isTimed(),
            pending.durationPerSide(),
            pending.durationPerMove(),
            false, // 对方退出，我也取消准备
            false
        );
        LobbyState newState = new LobbyState(updated, old.ongoingSession(), old.invitations());
        publish(newState, ChangeReason.PENDING_UPDATED);
    }

    /**
     * 玩家准备状态变化
     */
    public void onPlayerReady(String sessionId, String userId, boolean ready) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();
        if (pending == null || !Objects.equals(pending.sessionId(), sessionId)) return;

        boolean creatorReady = pending.creatorReady();
        boolean targetReady = pending.targetReady();

        if (Objects.equals(userId, pending.creatorId())) {
            creatorReady = ready;
        } else if (Objects.equals(userId, pending.targetId())) {
            targetReady = ready;
        }

        PendingSessionInfo updated = new PendingSessionInfo(
            pending.sessionId(),
            pending.creatorId(),
            pending.creatorUsername(),
            pending.creatorSide(),
            pending.targetId(),
            pending.targetUsername(),
            pending.fenCode(),
            pending.isTimed(),
            pending.durationPerSide(),
            pending.durationPerMove(),
            creatorReady,
            targetReady
        );
        LobbyState newState = new LobbyState(updated, old.ongoingSession(), old.invitations());
        publish(newState, ChangeReason.PENDING_UPDATED);
    }

    /**
     * Pending Session 被取消
     */
    public void onSessionCancelled(String sessionId) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();

        // 可能是我的 pending 被取消
        if (pending != null && Objects.equals(pending.sessionId(), sessionId)) {
            LobbyState newState = new LobbyState(null, old.ongoingSession(), old.invitations());
            publish(newState, ChangeReason.PENDING_CANCELLED);
            return;
        }

        // 可能是邀请被取消
        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        boolean removed = newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), sessionId));
        if (removed) {
            LobbyState newState = new LobbyState(old.pendingSession(), old.ongoingSession(), List.copyOf(newInvitations));
            publish(newState, ChangeReason.INVITATION_REMOVED);
        }
    }

    /**
     * 对局开始
     */
    public void onGameStart(GameSessionInfo session) {
        // 清除 pending，设置 ongoing
        LobbyState old = getState();
        // 同时移除对应的邀请（如果有）
        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), session.sessionId()));
        LobbyState newState = new LobbyState(null, session, List.copyOf(newInvitations));
        publish(newState, ChangeReason.GAME_STARTED);
    }

    /**
     * 对局结束
     */
    public void onGameEnd(String sessionId) {
        LobbyState old = getState();
        if (old.ongoingSession() != null && Objects.equals(old.ongoingSession().sessionId(), sessionId)) {
            LobbyState newState = new LobbyState(old.pendingSession(), null, old.invitations());
            publish(newState, ChangeReason.GAME_ENDED);
        }
    }

    /**
     * 游戏状态同步（用于恢复走棋状态等）
     */
    public void onGameStateSync(GameSessionInfo session) {
        LobbyState old = getState();
        LobbyState newState = new LobbyState(old.pendingSession(), session, old.invitations());
        publish(newState, ChangeReason.GAME_STATE_SYNCED);
    }

    /**
     * 清空状态（登出时）
     */
    public void clear() {
        publish(LobbyState.EMPTY, ChangeReason.INITIALIZED);
    }

    // ==================== 内部方法 ====================

    private void publish(LobbyState newState, ChangeReason reason) {
        Runnable update = () -> {
            stateProperty.set(newState);
            for (StateChangeListener listener : listeners) {
                try {
                    listener.onStateChanged(newState, reason);
                } catch (Exception e) {
                    System.err.println("[LobbyStateManager] Listener error: " + e.getMessage());
                }
            }
        };

        if (Platform.isFxApplicationThread()) {
            update.run();
        } else {
            Platform.runLater(update);
        }
    }

    private LobbyStateManager() {}
}
