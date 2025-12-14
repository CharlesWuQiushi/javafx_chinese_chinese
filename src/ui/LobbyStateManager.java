package ui;

import client.TcpClient.*;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

public final class LobbyStateManager {

    private static final LobbyStateManager INSTANCE = new LobbyStateManager();

    public static LobbyStateManager getInstance() {
        return INSTANCE;
    }

    public record LobbyState(
            PendingSessionInfo pendingSession,
            GameSessionInfo ongoingSession,
            List<PendingSessionInfo> invitations) {
        public static final LobbyState EMPTY = new LobbyState(null, null, List.of());

        public boolean hasPending() {
            return pendingSession != null;
        }

        public boolean hasOngoing() {
            return ongoingSession != null;
        }

        public boolean hasInvitations() {
            return !invitations.isEmpty();
        }
    }

    private final SimpleObjectProperty<LobbyState> stateProperty = new SimpleObjectProperty<>(LobbyState.EMPTY);

    public ReadOnlyObjectProperty<LobbyState> stateProperty() {
        return stateProperty;
    }

    public LobbyState getState() {
        return stateProperty.get();
    }

    @FunctionalInterface
    public interface StateChangeListener {
        void onStateChanged(LobbyState newState, ChangeReason reason);
    }

    public enum ChangeReason {
        INITIALIZED,
        PENDING_CREATED,
        PENDING_UPDATED,
        PENDING_CANCELLED,
        INVITATION_RECEIVED,
        INVITATION_REMOVED,
        GAME_STARTED,
        GAME_ENDED,
        GAME_STATE_SYNCED
    }

    private final List<StateChangeListener> listeners = new CopyOnWriteArrayList<>();

    public void addListener(StateChangeListener listener) {
        listeners.add(listener);
    }

    public void removeListener(StateChangeListener listener) {
        listeners.remove(listener);
    }

    public void initFromReconnectState(ReconnectState state) {
        if (state == null) {
            publish(LobbyState.EMPTY, ChangeReason.INITIALIZED);
            return;
        }
        LobbyState newState = new LobbyState(
                state.pendingSession(),
                state.ongoingSession(),
                state.invitations() != null ? List.copyOf(state.invitations()) : List.of());
        publish(newState, ChangeReason.INITIALIZED);
    }

    public void onSessionCreated(PendingSessionInfo session) {
        LobbyState old = getState();
        LobbyState newState = new LobbyState(session, old.ongoingSession(), old.invitations());
        publish(newState, ChangeReason.PENDING_CREATED);
    }

    public void onInvitationReceived(PendingSessionInfo invitation) {
        LobbyState old = getState();
        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        newInvitations.removeIf(inv -> inv.sessionId().equals(invitation.sessionId()));
        newInvitations.add(invitation);
        LobbyState newState = new LobbyState(old.pendingSession(), old.ongoingSession(), List.copyOf(newInvitations));
        publish(newState, ChangeReason.INVITATION_RECEIVED);
    }

    public void onInvitationRemoved(String sessionId) {
        LobbyState old = getState();
        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        newInvitations.removeIf(inv -> inv.sessionId().equals(sessionId));
        LobbyState newState = new LobbyState(old.pendingSession(), old.ongoingSession(), List.copyOf(newInvitations));
        publish(newState, ChangeReason.INVITATION_REMOVED);
    }

    public void onPlayerJoined(String sessionId, String targetId, String targetUsername) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();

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
                    false);
            LobbyState newState = new LobbyState(updated, old.ongoingSession(), old.invitations());
            publish(newState, ChangeReason.PENDING_UPDATED);
            return;
        }

        String myId = ui.Main.getCurrentUser() != null ? ui.Main.getCurrentUser().id().toString() : "";
        if (Objects.equals(myId, targetId)) {
            PendingSessionInfo invitation = old.invitations().stream()
                    .filter(inv -> Objects.equals(inv.sessionId(), sessionId))
                    .findFirst()
                    .orElse(null);

            if (invitation != null) {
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
                        false);

                List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
                newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), sessionId));

                LobbyState newState = new LobbyState(joinedPending, old.ongoingSession(), List.copyOf(newInvitations));
                publish(newState, ChangeReason.PENDING_UPDATED);
            }
        }
    }

    public void onPlayerQuit(String sessionId, String userId) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();
        if (pending == null || !Objects.equals(pending.sessionId(), sessionId))
            return;

        String myId = ui.Main.getCurrentUser() != null ? ui.Main.getCurrentUser().id().toString() : "";

        if (Objects.equals(userId, myId)) {
            LobbyState newState = new LobbyState(null, old.ongoingSession(), old.invitations());
            publish(newState, ChangeReason.PENDING_UPDATED);
            return;
        }

        PendingSessionInfo updated = new PendingSessionInfo(
                pending.sessionId(),
                pending.creatorId(),
                pending.creatorUsername(),
                pending.creatorSide(),
                null, null,
                pending.fenCode(),
                pending.isTimed(),
                pending.durationPerSide(),
                pending.durationPerMove(),
                false,
                false);
        LobbyState newState = new LobbyState(updated, old.ongoingSession(), old.invitations());
        publish(newState, ChangeReason.PENDING_UPDATED);
    }

    public void onPlayerReady(String sessionId, String userId, boolean ready) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();
        if (pending == null || !Objects.equals(pending.sessionId(), sessionId))
            return;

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
                targetReady);
        LobbyState newState = new LobbyState(updated, old.ongoingSession(), old.invitations());
        publish(newState, ChangeReason.PENDING_UPDATED);
    }

    public void onSessionCancelled(String sessionId) {
        LobbyState old = getState();
        PendingSessionInfo pending = old.pendingSession();

        if (pending != null && Objects.equals(pending.sessionId(), sessionId)) {
            LobbyState newState = new LobbyState(null, old.ongoingSession(), old.invitations());
            publish(newState, ChangeReason.PENDING_CANCELLED);
            return;
        }

        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        boolean removed = newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), sessionId));
        if (removed) {
            LobbyState newState = new LobbyState(old.pendingSession(), old.ongoingSession(),
                    List.copyOf(newInvitations));
            publish(newState, ChangeReason.INVITATION_REMOVED);
        }
    }

    public void onGameStart(GameSessionInfo session) {

        LobbyState old = getState();

        List<PendingSessionInfo> newInvitations = new ArrayList<>(old.invitations());
        newInvitations.removeIf(inv -> Objects.equals(inv.sessionId(), session.sessionId()));
        LobbyState newState = new LobbyState(null, session, List.copyOf(newInvitations));
        publish(newState, ChangeReason.GAME_STARTED);
    }

    public void onGameEnd(String sessionId) {
        LobbyState old = getState();
        if (old.ongoingSession() != null && Objects.equals(old.ongoingSession().sessionId(), sessionId)) {
            LobbyState newState = new LobbyState(old.pendingSession(), null, old.invitations());
            publish(newState, ChangeReason.GAME_ENDED);
        }
    }

    public void onGameStateSync(GameSessionInfo session) {
        LobbyState old = getState();
        LobbyState newState = new LobbyState(old.pendingSession(), session, old.invitations());
        publish(newState, ChangeReason.GAME_STATE_SYNCED);
    }

    public void clear() {
        publish(LobbyState.EMPTY, ChangeReason.INITIALIZED);
    }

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

    private LobbyStateManager() {
    }
}
