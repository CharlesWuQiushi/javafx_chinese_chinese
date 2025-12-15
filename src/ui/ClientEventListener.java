package ui;

import client.TcpClient;
import client.TcpClient.*;
import javafx.application.Platform;
import ui.components.ModernDialog;

public class ClientEventListener implements TcpClient.EventHandler {

    private static final ClientEventListener INSTANCE = new ClientEventListener();

    private TcpClient tcpClient;
    private ChessboardController2 chessboardController2;
    private GameLobbyController2 gameLobbyController2;

    private final LobbyStateManager stateManager = LobbyStateManager.getInstance();
    private GameSessionInfo pendingGameStart;

    private ClientEventListener() {
    }

    public static ClientEventListener getInstance() {
        return INSTANCE;
    }

    public void setTcpClient(TcpClient client) {
        this.tcpClient = client;
    }

    public void setChessboardController2(ChessboardController2 ctrl) {
        this.chessboardController2 = ctrl;
    }

    public void setGameLobbyController2(GameLobbyController2 ctrl) {
        this.gameLobbyController2 = ctrl;
    }

    public TcpClient getTcpClient() {
        return tcpClient;
    }

    public GameSessionInfo getPendingGameStart() {
        return pendingGameStart;
    }

    public void clearPendingGameStart() {
        pendingGameStart = null;
    }

    public void setPendingGameStart(GameSessionInfo session) {
        this.pendingGameStart = session;
    }


    @Override
    public void onEvent(ServerEvent event) {
        Platform.runLater(() -> dispatch(event));
    }

    private void dispatch(ServerEvent event) {
        switch (event) {
            // CONNECTION
            case Connected e -> log("Connected: " + e.message());
            case Authenticated e -> onAuthenticated(e.state());
            case Kicked e -> {
                stateManager.clear();
                showError("连接断开", e.reason());
                Main.switchTo(Main.AppScene.WELCOME);
            }
            case Disconnected e -> showError("连接断开", e.reason());
            case RequestError e -> showError("错误 [" + e.code() + "]", e.message());
            case Pong e -> {}

            // Phase 1
            case SessionCreated e -> onSessionCreated(e.session());
            case SessionInvite e -> onSessionInvite(e.session());
            case InviteSent e -> showInfo("邀请已发送", "已邀请 " + e.targetUsername());
            case InvitationDeclined e -> {
                showInfo("邀请被拒绝", e.declinedBy() + " 拒绝了邀请");
            }
            case InvitationAutoDeclined e -> log("邀请自动拒绝: " + e.reason());
            case PlayerJoined e -> onPlayerJoined(e);
            case PlayerQuit e -> onPlayerQuit(e);
            case PlayerReady e -> onPlayerReady(e);
            case SessionCancelled e -> onSessionCancelled(e);

            // Phase 2
            case GameStart e -> onGameStart(e.session(), e.message());
            case Move e -> {
                if (chessboardController2 != null)
                    chessboardController2.handleRemoteMove(e);
            }
            case Undo e -> {
                if (chessboardController2 != null)
                    chessboardController2.handleRemoteUndo(e);
            }
            case DrawRequest e -> onDrawRequest(e.sessionId());
            case DrawReply e -> {
                if (e.accepted()) {
                    if (chessboardController2 != null)
                        chessboardController2.handleDrawAccepted();
                } else {
                    showInfo("和棋回复", "对方拒绝和棋");
                }
            }
            case Resign e -> {
                if (chessboardController2 != null)
                    chessboardController2.handleResignReceived(e.playerId(), e.winnerId());
                else
                    showInfo("认输", e.message());
            }
            case GameEnd e -> onGameEnd(e);
            case GameState e -> onGameState(e.session());

            default -> log("未知事件: " + event.getClass().getName());
        }
    }

    private void onAuthenticated(ReconnectState state) {
        stateManager.initFromReconnectState(state);

        if (state.hasOngoingSession()) {
            pendingGameStart = state.ongoingSession();
            Main.switchTo(Main.AppScene.CHESSBOARD);
            showInfo("对局已恢复", "已恢复到进行中的对局");
        } else if (state.hasPendingSession()) {
            showInfo("待处理对局", "您有一个待开始的对局");
        } else if (!state.invitations().isEmpty()) {
            showInfo("新邀请", "您有 " + state.invitations().size() + " 个待处理的邀请");
        }
    }

    private void onSessionCreated(PendingSessionInfo session) {
        stateManager.onSessionCreated(session);
        showInfo("对局已创建", "您执" + (session.creatorSide().equals("RED") ? "红" : "黑") + "方。\n计时: " +
                (session.isTimed() ? (session.durationPerSide() / 60 + " 分钟/方，每步计时 " + session.durationPerMove() + " 秒") : "不计时"));

        if (gameLobbyController2 != null) {
            gameLobbyController2.onPendingSessionCreated(session);
        }
    }

    private void onSessionInvite(PendingSessionInfo session) {
        stateManager.onInvitationReceived(session);

        ModernDialog.showInfo(Main.getPrimaryStage(),
                "收到对局邀请",
                session.creatorUsername() + " 邀请您对弈\n请在「新对局」页签中查看");
    }

    private void onPlayerJoined(PlayerJoined e) {
        stateManager.onPlayerJoined(e.sessionId(), e.userId(), e.username());
        showInfo("玩家加入", e.username() + " 已加入对局");
    }

    private void onPlayerQuit(PlayerQuit e) {
        stateManager.onPlayerQuit(e.sessionId(), e.userId());
        showInfo("玩家退出", e.username() + " 已退出对局");
    }

    private void onPlayerReady(PlayerReady e) {
        stateManager.onPlayerReady(e.sessionId(), e.userId(), e.ready());
    }

    private void onSessionCancelled(SessionCancelled e) {
        stateManager.onSessionCancelled(e.sessionId());
        showInfo("对局已取消", e.message());
    }

    private void onGameStart(GameSessionInfo session, String message) {
        stateManager.onGameStart(session);
        pendingGameStart = session;
        Main.switchTo(Main.AppScene.CHESSBOARD);
        if (message != null && !message.isEmpty()) {
            showInfo("对局开始", message);
        }
    }

    private void onGameEnd(GameEnd e) {
        stateManager.onGameEnd(e.sessionId());
        if (chessboardController2 != null) {
            chessboardController2.onGameEnded();
        }
    }

    private void onGameState(GameSessionInfo session) {
        stateManager.onGameStateSync(session);
        if (chessboardController2 != null) {
            chessboardController2.syncGameState(session);
        }
    }

    private void onDrawRequest(String sessionId) {
        boolean accept = ModernDialog.showConfirm(Main.getPrimaryStage(),
                "和棋请求", "对方请求和棋，是否接受？");
        if (tcpClient != null)
            tcpClient.replyDraw(sessionId, accept);
    }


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
