package ui;

import client.TcpClient;
import client.TcpClient.*;
import javafx.application.Platform;

/**
 * TCP 事件监听器 - 单例模式
 * <p>
 * 职责：
 * 1. 实现 TcpClient.EventHandler 接收服务器推送事件
 * 2. 桥接 TcpClient 与 UI 控制器（ChessboardController, GameLobbyController）
 * 3. 缓存重连状态供 UI 层查询
 * <p>
 * 使用 Java 25 现代特性：pattern matching switch
 */
public class ClientEventListener implements TcpClient.EventHandler {
    
    private static final ClientEventListener INSTANCE = new ClientEventListener();
    
    // 依赖
    private TcpClient tcpClient;
    private ChessboardController chessboardController;
    private GameLobbyController gameLobbyController;
    
    // 状态缓存
    private GameSessionInfo pendingGameStart;   // 待初始化的对局信息
    private ReconnectState cachedReconnectState;
    
    private ClientEventListener() {}
    
    // ==================== 访问器 ====================
    
    public static ClientEventListener getInstance() { return INSTANCE; }
    
    public void setTcpClient(TcpClient client) { this.tcpClient = client; }
    public void setChessboardController(ChessboardController ctrl) { this.chessboardController = ctrl; }
    public void setGameLobbyController(GameLobbyController ctrl) { this.gameLobbyController = ctrl; }
    
    public TcpClient getTcpClient() { return tcpClient; }
    public GameSessionInfo getPendingGameStart() { return pendingGameStart; }
    public void clearPendingGameStart() { pendingGameStart = null; }
    public ReconnectState getCachedReconnectState() { return cachedReconnectState; }
    
    // ==================== 事件处理 ====================
    
    @Override
    public void onEvent(ServerEvent event) {
        Platform.runLater(() -> dispatch(event));
    }
    
    private void dispatch(ServerEvent event) {
        switch (event) {
            // === 连接事件 ===
            case Connected e -> log("Connected: " + e.message());
            case Authenticated e -> onAuthenticated(e.state());
            case Kicked e -> { showError("连接断开", e.reason()); Main.switchTo(Main.AppScene.WELCOME); }
            case Disconnected e -> showError("连接断开", e.reason());
            case RequestError e -> showError("错误 [" + e.code() + "]", e.message());
            case Pong e -> {} // 忽略心跳响应
            
            // === Phase 1: 对局准备事件 ===
            case SessionCreated e -> onSessionCreated(e.session());
            case SessionInvite e -> onSessionInvite(e.session());
            case InviteSent e -> showInfo("邀请已发送", "已邀请 " + e.targetUsername());
            case InvitationDeclined e -> showInfo("邀请被拒绝", e.declinedBy() + " 拒绝了邀请");
            case InvitationAutoDeclined e -> log("邀请自动拒绝: " + e.reason());
            case PlayerJoined e -> onPlayerJoined(e);
            case PlayerQuit e -> onPlayerQuit(e);
            case PlayerReady e -> onPlayerReady(e);
            case SessionCancelled e -> onSessionCancelled(e);
            
            // === Phase 2: 游戏进行事件 ===
            case GameStart e -> onGameStart(e.session(), e.message());
            case Move e -> { if (chessboardController != null) chessboardController.handleRemoteMove(e); }
            case Undo e -> { if (chessboardController != null) chessboardController.handleRemoteUndo(e); }
            case DrawRequest e -> onDrawRequest(e.sessionId());
            case DrawReply e -> showInfo("和棋回复", e.accepted() ? "对方接受和棋" : "对方拒绝和棋");
            case Resign e -> { showInfo("认输", e.message()); if (chessboardController != null) chessboardController.onGameEnded(); }
            case GameEnd e -> { showInfo("对局结束", e.result()); if (chessboardController != null) chessboardController.onGameEnded(); }
            case GameState e -> { if (chessboardController != null) chessboardController.syncGameState(e.session()); }

            default -> log("未知事件: " + event.getClass().getName());
        }
    }
    
    // ==================== 事件处理方法 ====================
    
    private void onAuthenticated(ReconnectState state) {
        this.cachedReconnectState = state;
        if (gameLobbyController != null) gameLobbyController.updateReconnectState(state);
        
        if (state.hasOngoingSession()) {
            // 有进行中的对局，直接恢复
            pendingGameStart = state.ongoingSession();
            Main.switchTo(Main.AppScene.CHESSBOARD);
            showInfo("对局已恢复", "已恢复到进行中的对局");
        } else if (state.hasPendingSession()) {
            showInfo("待处理对局", "您有一个等待开始的对局");
        } else if (!state.invitations().isEmpty()) {
            showInfo("新邀请", "您有 " + state.invitations().size() + " 个待处理的邀请");
        }
    }
    
    private void onSessionCreated(PendingSessionInfo session) {
        showInfo("对局已创建", "您执 " + (session.creatorSide().equals("RED") ? "红" : "黑") + " 方");
        if (gameLobbyController != null) gameLobbyController.onPendingSessionCreated(session);
    }
    
    private void onSessionInvite(PendingSessionInfo session) {
        boolean accept = ModernDialog.showConfirm(Main.getPrimaryStage(), 
            "收到对局邀请", 
            session.creatorUsername() + " 邀请您对弈\n是否接受？");
        
        if (tcpClient != null) {
            if (accept) tcpClient.joinPending(session.sessionId());
            else tcpClient.declineInvitation(session.sessionId());
        }
    }
    
    private void onPlayerJoined(PlayerJoined e) {
        showInfo("玩家加入", e.username() + " 已加入对局");
        if (gameLobbyController != null) gameLobbyController.onPlayerJoined(e.sessionId(), e.username());
    }
    
    private void onPlayerQuit(PlayerQuit e) {
        showInfo("玩家退出", e.username() + " 已退出对局");
        if (gameLobbyController != null) gameLobbyController.onPlayerQuit(e.sessionId());
    }
    
    private void onPlayerReady(PlayerReady e) {
        if (gameLobbyController != null) gameLobbyController.onPlayerReadyChanged(e.sessionId(), e.userId(), e.ready());
    }
    
    private void onSessionCancelled(SessionCancelled e) {
        showInfo("对局已取消", e.message());
        if (gameLobbyController != null) gameLobbyController.onSessionCancelled(e.sessionId());
    }
    
    private void onGameStart(GameSessionInfo session, String message) {
        pendingGameStart = session;
        Main.switchTo(Main.AppScene.CHESSBOARD);
        if (message != null && !message.isEmpty()) showInfo("对局开始", message);
    }
    
    private void onDrawRequest(String sessionId) {
        boolean accept = ModernDialog.showConfirm(Main.getPrimaryStage(), 
            "和棋请求", "对方请求和棋，是否接受？");
        if (tcpClient != null) tcpClient.replyDraw(sessionId, accept);
    }
    
    // ==================== 工具方法 ====================
    
    private void showInfo(String title, String message) {
        ModernDialog.showInfo(Main.getPrimaryStage(), title, message);
    }
    
    private void showError(String title, String message) {
        ModernDialog.showError(Main.getPrimaryStage(), title, message);
    }
    
    private void log(String msg) {
        System.out.println("[TCP] " + msg);
    }
}
