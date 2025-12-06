package client;

/**
 * TCP 事件监听器接口
 * UI 层实现此接口以响应服务器推送的事件
 * 使用 Java 25 现代特性：sealed interface 确保类型安全
 */
public interface TcpEventListener {

    // ==================== 连接状态事件 ====================

    /** 连接成功 */
    void onConnected(String message);

    /** 连接断开 */
    void onDisconnected(String reason);

    /** 认证成功（收到 RECONNECT_STATE 或首次确认） */
    void onAuthenticated(TcpClient.ReconnectState state);

    /** 被踢出（在其他地方登录） */
    void onKicked(String reason);

    /** 收到错误 */
    void onError(String code, String message);

    // ==================== 对局邀请事件 ====================

    /** 收到对局邀请 */
    void onSessionInvite(TcpClient.SessionInvite invite);

    /** 对局创建成功（本方创建） */
    void onSessionCreated(TcpClient.SessionCreated session);

    /** 对局被取消 */
    void onSessionCancelled(String sessionId, String message);

    /** 其他邀请被自动取消（用户接受了一个邀请后） */
    void onSessionAutoCancelled(String sessionId, String reason);

    // ==================== 对局准备事件 ====================

    /** 玩家加入对局 */
    void onPlayerJoined(String sessionId, String username);

    /** 玩家准备 */
    void onPlayerReady(String sessionId, String username);

    /** 对局开始 */
    void onGameStart(TcpClient.GameStartInfo info);

    // ==================== 游戏进行事件 ====================

    /** 走棋（本方或对方） */
    void onMove(TcpClient.MoveInfo move);

    /** 悔棋 */
    void onUndo(TcpClient.UndoInfo undo);

    /** 收到和棋请求 */
    void onDrawRequest(String sessionId, String playerId);

    /** 和棋回复 */
    void onDrawReply(String sessionId, String playerId, boolean accepted, String result);

    /** 认输 */
    void onResign(TcpClient.ResignInfo resign);

    /** 对局结束 */
    void onGameEnd(TcpClient.GameEndInfo end);

    // ==================== 游戏状态查询结果 ====================

    /** 收到游戏状态 */
    void onGameState(TcpClient.GameStateInfo state);

    // ==================== 心跳事件 ====================

    /** 收到心跳（可选实现，默认忽略） */
    default void onHeartbeat() {}

    /** 收到 Pong 响应 */
    default void onPong() {}
}
