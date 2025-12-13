package ui;

import client.TcpClient;
import client.TcpEventListener;
import javafx.application.Platform;
import javafx.stage.Stage;

/**
 * 客户端事件监听器
 * 负责处理服务器推送的 TCP 事件，并更新 UI
 * 
 * 这是一个单例类，充当网络层(TcpClient)和UI层(Controllers)之间的桥梁。
 * 所有 UI 更新操作都自动封装在 Platform.runLater 中以确保线程安全。
 */
public class ClientEventListener implements TcpEventListener {

    private static final ClientEventListener INSTANCE = new ClientEventListener();
    
    // 持有 TcpClient 引用，以便在收到邀请等事件时能直接回复（如接受邀请）
    private TcpClient tcpClient;
    
    // 持有当前活跃的棋盘控制器，用于转发游戏内的事件（走棋、悔棋等）
    private ChessboardController chessboardController;
    
    // 持有当前活跃的大厅控制器，用于刷新待处理对局列表
    private GameLobbyController gameLobbyController;
    
    // 新增：暂存 GameStartInfo，供 Controller 初始化后获取
    private TcpClient.GameStartInfo pendingGameStart;

    private ClientEventListener() {}

    public static ClientEventListener getInstance() {
        return INSTANCE;
    }

    public void setTcpClient(TcpClient tcpClient) {
        this.tcpClient = tcpClient;
    }

    public void setChessboardController(ChessboardController controller) {
        this.chessboardController = controller;
    }

    public void setGameLobbyController(GameLobbyController controller) {
        this.gameLobbyController = controller;
    }

    public TcpClient.GameStartInfo getPendingGameStart() {
        return pendingGameStart;
    }

    public void clearPendingGameStart() {
        pendingGameStart = null;
    }

    // 添加字段和 getter
    private TcpClient.ReconnectState cachedReconnectState;
    
    public TcpClient.ReconnectState getCachedReconnectState() {
        return cachedReconnectState;
    }

    // 添加 getter：
    public TcpClient getTcpClient() {
        return tcpClient;
    }

    // ==================== 连接状态事件 ====================

    @Override
    public void onConnected(String message) {
        Platform.runLater(() -> {
            System.out.println("[TCP] 连接成功: " + message);
            // 可选：在状态栏显示连接状态
        });
    }

    @Override
    public void onDisconnected(String reason) {
        Platform.runLater(() -> {
            System.err.println("[TCP] 连接断开: " + reason);
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showError(stage, "连接断开", "与服务器的连接已断开：\n" + reason);
            // 可选：尝试重连或返回登录页
        });
    }

    @Override
    public void onAuthenticated(TcpClient.ReconnectState state) {
        Platform.runLater(() -> {
            System.out.println("[TCP] 认证成功");
            
            // 缓存状态（用于 GameLobby 显示未完成对局）
            this.cachedReconnectState = state;
            
            // 通知 GameLobbyController 刷新列表
            if (gameLobbyController != null) {
                gameLobbyController.updateReconnectState(state);
            }
            
            if (state.hasOngoingSession()) {
                // 如果有正在进行的对局，直接进入棋盘
                Main.switchTo(Main.AppScene.CHESSBOARD, "中国象棋 - 对局恢复");
                Stage stage = Main.getPrimaryStage();
                ModernDialog.showInfo(stage, "恢复对局", "检测到未完成的对局，已自动恢复。");
            }

            if (state.pendingSessionCount() > 0) {
                Stage stage = Main.getPrimaryStage();
                ModernDialog.showInfo(stage, "未完成对局", 
                    "您有 " + state.pendingSessionCount() + " 个未完成的对局，已在游戏大厅显示。");
                
            }
        });
    }

    @Override
    public void onKicked(String reason) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showError(stage, "下线通知", "您已被踢下线：\n" + reason);
            Main.switchTo(Main.AppScene.WELCOME);
        });
    }

    @Override
    public void onError(String code, String message) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showError(stage, "错误 (" + code + ")", message);
        });
    }

    // ==================== 对局邀请事件 ====================

    @Override
    public void onSessionInvite(TcpClient.SessionInvite invite) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            String mode = invite.isTimed() ? "计时赛 (" + (invite.duration()/60) + "分钟)" : "不计时";
            String msg = String.format("收到来自 %s 的对局邀请\n模式: %s\n是否接受？", invite.fromUsername(), mode);
            
            boolean accept = ModernDialog.showConfirm(stage, "对局邀请", msg);
            if (accept) {
                if (tcpClient != null) {
                    tcpClient.joinPending(invite.sessionId());
                }
            } else {
                // 拒绝邀请
                if (tcpClient != null) {
                    tcpClient.declineInvitation(invite.sessionId());
                }
            }
        });
    }

    @Override
    public void onPendingCreated(String sessionId, String fenCode, boolean isRed, boolean isTimed, int durationPerSide, int durationPerMove) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            String mode = isTimed ? "计时赛 (" + (durationPerSide/60) + "分钟)" : "不计时";
            String side = isRed ? "红方（先手）" : "黑方（后手）";
            ModernDialog.showInfo(stage, "对局创建", 
                "对局创建成功！\n模式: " + mode + "\n您执: " + side + "\n等待邀请玩家加入...");
            // 可选：更新大厅界面显示待处理对局
            if (gameLobbyController != null) {
                gameLobbyController.refreshPendingSessions();
            }
        });
    }

    @Override
    public void onInviteSent(String sessionId, String targetUsername) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfo(stage, "邀请已发送", "已向 " + targetUsername + " 发送对局邀请，等待对方响应...");
        });
    }

    @Override
    public void onInvitationDeclined(String sessionId, String declinedByUsername) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfo(stage, "邀请被拒绝", declinedByUsername + " 拒绝了您的对局邀请。");
        });
    }

    @Override
    public void onSessionCancelled(String sessionId, String message) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfo(stage, "对局取消", "对局已取消：" + message);
            // 更新大厅界面
            if (gameLobbyController != null) {
                gameLobbyController.refreshPendingSessions();
            }
        });
    }

    @Override
    public void onSessionAutoCancelled(String sessionId, String reason) {
        // 通常不需要弹窗，只需在日志记录
        System.out.println("[TCP] 邀请自动取消: " + reason);
    }

    // ==================== 对局准备事件 ====================

    @Override
    public void onPlayerJoined(String sessionId, String username) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfo(stage, "玩家加入", "玩家 " + username + " 已加入对局！");
        });
    }

    @Override
    public void onPlayerQuit(String sessionId, String username) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfo(stage, "玩家退出", "玩家 " + username + " 已退出对局。");
            // 更新大厅界面
            if (gameLobbyController != null) {
                gameLobbyController.refreshPendingSessions();
            }
        });
    }

    @Override
    public void onPlayerReady(String sessionId, String username) {
        Platform.runLater(() -> {
            System.out.println("玩家 " + username + " 已准备");
            // 可以在大厅显示准备状态，或者直接等待 onGameStart
            ModernDialog.showInfo(Main.getPrimaryStage(), "准备就绪", 
                "玩家 " + username + " 已准备，对局即将开始...");
        });
    }

    @Override
    public void onPlayerUnready(String sessionId, String username) {
        Platform.runLater(() -> {
            System.out.println("玩家 " + username + " 取消准备");
        });
    }

    @Override
    public void onGameStart(TcpClient.GameStartInfo info) {
        Platform.runLater(() -> {
            // 暂存信息
            this.pendingGameStart = info;
            
            // 切换到棋盘界面
            Main.switchTo(Main.AppScene.CHESSBOARD);
            
            // 注意：切换场景后 chessboardController 会在 initialize() 中重新注册
            // Controller 的 initialize() 应检查 pendingGameStart 并初始化
        });
    }

    // ==================== 游戏进行事件 ====================

    @Override
    public void onMove(TcpClient.MoveInfo move) {
        Platform.runLater(() -> {
            if (chessboardController != null) {
                chessboardController.handleRemoteMove(move); // ✅ 修复：取消注释
            }
        });
    }

    @Override
    public void onUndo(TcpClient.UndoInfo undo) {
        Platform.runLater(() -> {
            if (chessboardController != null) {
                chessboardController.handleRemoteUndo(undo); // ✅ 修复：添加调用
            }
        });
    }

    @Override
    public void onDrawRequest(String sessionId, String playerId) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            boolean agree = ModernDialog.showConfirm(stage, "求和请求", "对方请求和棋，是否同意？");
            if (tcpClient != null) {
                tcpClient.drawReply(sessionId, agree); // ✅ 修复：正确调用 drawReply
            }
        });
    }

    @Override
    public void onDrawReply(String sessionId, String playerId, boolean accepted, String result) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            if (accepted) {
                ModernDialog.showInfo(stage, "和棋", "对方同意了和棋请求，对局结束。");
            } else {
                ModernDialog.showInfo(stage, "和棋拒绝", "对方拒绝了和棋请求。");
            }
        });
    }

    @Override
    public void onResign(TcpClient.ResignInfo resign) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfo(stage, "认输", "对方认输了！恭喜你获胜！");
            
            // 锁定棋盘
            if (chessboardController != null) {
                // 调用公开方法禁用按钮
                chessboardController.onGameEnded();
            }
        });
    }

    @Override
    public void onGameEnd(TcpClient.GameEndInfo end) {
        Platform.runLater(() -> {
            Stage stage = Main.getPrimaryStage();
            ModernDialog.showInfoLarge(stage, "对局结束", 
                "结果: " + end.result() + "\n" +
                "原因: " + end.verdict() + "\n" +
                end.message());
        });
    }

    // ==================== 游戏状态查询结果 ====================

    @Override
    public void onGameState(TcpClient.GameStateInfo state) {
        Platform.runLater(() -> {
            if (chessboardController != null) {
                chessboardController.syncGameState(state); // ✅ 修复：取消注释
            }
        });
    }
}