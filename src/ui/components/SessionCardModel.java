package ui.components;

import client.TcpClient.GameSessionInfo;
import client.TcpClient.PendingSessionInfo;
import client.HttpsClient.SessionSummary;
import ui.Main;

import java.util.Objects;

/**
 * SessionCard 通用数据模型
 * 
 * <p>统一描述各种对局状态：历史、进行中、待开始、邀请。
 * 包含用于生成动作按钮的状态信息。
 * 
 * <p>使用 Builder 模式构建，支持从各种数据源转换。
 */
public record SessionCardModel(
    Phase phase,
    String sessionId,
    String title,
    String subtitle,
    String metaLeft,
    String metaRight,
    String previewFen,
    String statusText,
    // 计时信息
    boolean timed,
    int durationPerSide,
    int durationPerMove,
    // 准备状态（仅 PENDING_JOINED 阶段使用）
    boolean myReady,
    boolean opponentReady,
    // 身份信息
    boolean isCreator,
    // 额外上下文
    String opponentName
) {

    /**
     * 对局阶段 - 决定可用的操作
     */
    public enum Phase {
        /** 历史对局（已结束） */
        HISTORY,
        /** 进行中的对局 */
        ONGOING,
        /** 我创建的待开始对局，等待对手加入 */
        PENDING_WAITING,
        /** 我创建的待开始对局，对手已加入，等待双方准备 */
        PENDING_JOINED,
        /** 收到的邀请 */
        INVITATION
    }

    // ==================== 工厂方法 ====================

    /**
     * 从进行中的对局创建
     */
    public static SessionCardModel fromOngoing(GameSessionInfo session) {
        String myId = Main.getCurrentUser() != null ? Main.getCurrentUser().id().toString() : "";
        boolean isRed = Objects.equals(myId, session.redPlayerId());
        String opponentId = isRed ? session.blackPlayerId() : session.redPlayerId();

        return new SessionCardModel(
            Phase.ONGOING,
            session.sessionId(),
            "进行中的对局",
            "轮到: " + (session.currentSide().equals("RED") ? "红方" : "黑方"),
            session.isTimed() ? ("计时 " + session.durationPerSide() + "s") : "不计时",
            "第 " + session.moveCount() + " 步",
            session.fenCode(),
            isMyTurn(session) ? "轮到你" : "等待对手",
            session.isTimed(),
            session.durationPerSide(),
            session.durationPerMove(),
            false, false,
            true,  // ongoing 对局 isCreator 不重要
            opponentId
        );
    }

    /**
     * 从待开始的对局创建（我创建的）
     */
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
            : "等待对手加入...";

        String statusText = pending.isTargetJoined()
            ? formatReadyStatus(myReady, opponentReady)
            : "等待中";

        return new SessionCardModel(
            phase,
            pending.sessionId(),
            "待开始",
            subtitle,
            pending.isTimed() ? ("计时 " + pending.durationPerSide() + "s") : "不计时",
            "执 " + (pending.creatorSide().equals("RED") ? "红" : "黑") + " 方",
            pending.fenCode(),
            statusText,
            pending.isTimed(),
            pending.durationPerSide(),
            pending.durationPerMove(),
            myReady,
            opponentReady,
            isCreator,
            pending.targetUsername()
        );
    }

    /**
     * 从邀请创建
     */
    public static SessionCardModel fromInvitation(PendingSessionInfo invitation) {
        return new SessionCardModel(
            Phase.INVITATION,
            invitation.sessionId(),
            "收到邀请",
            invitation.creatorUsername() + " 邀请你对弈",
            invitation.isTimed() ? ("计时 " + invitation.durationPerSide() + "s") : "不计时",
            "对方执 " + (invitation.creatorSide().equals("RED") ? "红" : "黑") + " 方",
            invitation.fenCode(),
            "待处理",
            invitation.isTimed(),
            invitation.durationPerSide(),
            invitation.durationPerMove(),
            false, false,
            false,  // 邀请者不是创建者
            invitation.creatorUsername()
        );
    }

    /**
     * 从历史对局创建（占位，需要扩展 SessionSummary）
     */
    public static SessionCardModel fromHistory(String sessionId, String opponent, String status, 
                                                String createdAt, String fenCode) {
        return new SessionCardModel(
            Phase.HISTORY,
            sessionId,
            "对手: " + opponent,
            "Session " + sessionId,
            status,
            createdAt,
            fenCode,
            status,
            false, 0, 0,
            false, false,
            true,  // 历史对局 isCreator 不重要
            opponent
        );
    }

    // ==================== 辅助方法 ====================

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
