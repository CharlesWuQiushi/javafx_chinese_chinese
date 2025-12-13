package ui.components;

/**
 * Lobby 右侧列表通用条目模型（历史对局 / 新对局 / 邀请 / 进行中）统一。
 *
 * 设计目标：
 * - UI 组件（SessionCard）只依赖这个 model，不直接依赖 HttpsClient/TcpClient 类型。
 * - 支持逐步扩展字段（例如 ELO、步数、结果等），而不破坏 FXML。
 */
public record LobbySessionCardModel(
    Kind kind,
    String sessionId,
    String title,
    String subtitle,
    String metaLeft,
    String metaRight,
    String previewFen,
    boolean timed,
    Integer durationPerSide,
    Integer durationPerMove,
    String statusText
) {

    public enum Kind {
        HISTORY,
        ONGOING,
        PENDING_CREATED,
        INVITATION
    }
}
