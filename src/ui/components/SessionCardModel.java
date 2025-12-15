package ui.components;

import client.TcpClient.GameSessionInfo;
import client.TcpClient.PendingSessionInfo;
import ui.Main;

import java.util.Objects;

public record SessionCardModel(
    Phase phase,
    String sessionId,
    String title,
    String subtitle,
    String metaLeft,
    String metaRight,
    String previewFen,
    String statusText,
    boolean timed,
    int durationPerSide,
    int durationPerMove,
    boolean myReady,
    boolean opponentReady,
    boolean isCreator,
    String opponentName,
    String redPlayerName,
    String blackPlayerName,
    boolean isRedFirst  // 新增：是否红方先手
) {

    public enum Phase {
        HISTORY,
        ONGOING,
        PENDING_WAITING,
        PENDING_JOINED,
        INVITATION
    }

    public static SessionCardModel fromOngoing(GameSessionInfo session) {
        String myId = Main.getCurrentUser() != null ? Main.getCurrentUser().id().toString() : "";
        boolean isRed = Objects.equals(myId, session.redPlayerId());
        String opponentName = isRed ? session.blackPlayerName() : session.redPlayerName();
        return new SessionCardModel(
            Phase.ONGOING,
            session.sessionId(),
            "进行中的对局",
            "轮到: " + (session.currentSide().equals("RED") ? "红方" : "黑方"),
            session.isTimed() ? ("计时 " + session.durationPerSide() + "s") : "不计时",
            "",  // 移除步数显示
            session.fenCode(),
            isMyTurn(session) ? "轮到你" : "等待对手",
            session.isTimed(),
            session.durationPerSide(),
            session.durationPerMove(),
            false, false,
            true,
            opponentName,
            session.redPlayerName(),
            session.blackPlayerName(),
            session.isRedFirst()
        );
    }

    public static SessionCardModel fromPending(PendingSessionInfo pending) {
        String myId = Main.getCurrentUser() != null ? Main.getCurrentUser().id().toString() : "";
        boolean isCreator = Objects.equals(myId, pending.creatorId());

        Phase phase;
        boolean myReady;
        boolean opponentReady;

        if (!pending.isTargetJoined()) {
            phase = Phase.PENDING_WAITING;
            myReady = pending.creatorReady();
            opponentReady = false;
        } else {
            phase = Phase.PENDING_JOINED;
            if (isCreator) {
                myReady = pending.creatorReady();
                opponentReady = pending.targetReady();
            } else {
                myReady = pending.targetReady();
                opponentReady = pending.creatorReady();
            }
        }

        String subtitle = pending.isTargetJoined()
            ? "对手: " + pending.targetUsername()
            : "等待对手加入…";

        String statusText = pending.isTargetJoined()
            ? formatReadyStatus(myReady, opponentReady)
            : "等待中";

        return new SessionCardModel(
            phase,
            pending.sessionId(),
            "待开始",
            subtitle,
            pending.isTimed() ? ("计时 " + pending.durationPerSide() + "s") : "不计时",
            "执 " + (pending.creatorId().equals(myId) ?
                (pending.creatorSide().equals ("RED") ? "红" : "黑")
                : (pending.creatorSide().equals ("RED") ? "黑" : "红")) + " 方",
            pending.fenCode(),
            statusText,
            pending.isTimed(),
            pending.durationPerSide(),
            pending.durationPerMove(),
            myReady,
            opponentReady,
            isCreator,
            pending.targetUsername(),
            null, null,  // pending session 暂无红黑方用户名
            true  // pending 默认红方先手
        );
    }

    public static SessionCardModel fromInvitation(PendingSessionInfo invitation) {
        return new SessionCardModel(
            Phase.INVITATION,
            invitation.sessionId(),
            "收到邀请",
            invitation.creatorUsername() + " 邀请你对弈",
            invitation.isTimed() ? ("计时 " + invitation.durationPerSide() + "s") : "不计时",
            "本方执 " + (invitation.creatorSide().equals("RED") ? "黑" : "红") + " 方",
            invitation.fenCode(),
            "待处理",
            invitation.isTimed(),
            invitation.durationPerSide(),
            invitation.durationPerMove(),
            false, false,
            false,  // 邀请者不是创建者
            invitation.creatorUsername(),
            null, null,  // invitation 暂无红黑方用户名
            true  // invitation 默认红方先手
        );
    }

    public static SessionCardModel fromHistory(String sessionId, String redPlayerName, String blackPlayerName,
                                                String status, String createdAt, String fenCode, boolean isRedFirst) {
        return new SessionCardModel(
            Phase.HISTORY,
            sessionId,
            null,  // title 由 Controller 动态生成
            null,  // subtitle 由 Controller 动态生成
            status,
            createdAt,
            fenCode,
            status,
            false, 0, 0,
            false, false,
            true,
            null,  // opponentName 不再使用
            redPlayerName,
            blackPlayerName,
            isRedFirst
        );
    }

    /**
     * 将英文状态码转换为中文显示
     */
    public static String translateStatus(String status) {
        if (status == null) return "";
        return switch (status) {
            case "RED_WIN" -> "红方胜";
            case "BLACK_WIN" -> "黑方胜";
            case "DRAW", "REQUESTED_DRAW" -> "和棋";
            case "ONGOING" -> "进行中";
            case "CANCELLED" -> "已取消";
            default -> status;
        };
    }

    private static boolean isMyTurn(GameSessionInfo session) {
        String myId = Main.getCurrentUser() != null ? Main.getCurrentUser().id().toString() : "";
        return Objects.equals(myId, session.currentPlayerId());
    }

    private static String formatReadyStatus(boolean myReady, boolean opponentReady) {
        if (myReady && opponentReady) return "双方已准备";
        if (myReady) return "等待对手准备";
        if (opponentReady) return "对手已准备";
        return "等待双方准备";
    }
}
