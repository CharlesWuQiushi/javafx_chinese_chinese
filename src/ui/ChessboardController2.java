package ui;

import client.TcpClient;
import core.*;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.layout.BorderPane;
import session.Session;
import ui.components.ChessBoardPanel;
import ui.components.ModernDialog;

import java.net.URL;
import java.util.*;

/**
 * 棋盘控制器 v2 - 使用统一的 ChessBoardPanel 组件
 * 
 * 数据流：
 * 1. 初始化：ClientEventListener.getPendingGameStart() → initNetworkGame()
 * 2. 走棋：本地 → TcpClient.move() → 服务器 → handleRemoteMove()
 * 3. 悔棋：TcpClient.Undo → handleRemoteUndo()
 * 4. 状态同步：TcpClient.GameState → syncGameState()
 * 5. 和棋/认输：通过 ClientEventListener 回调
 */
public class ChessboardController2 implements Initializable {

    @FXML private BorderPane root;
    
    // 统一棋盘面板
    private ChessBoardPanel chessBoardPanel;
    
    // 核心状态
    private Session session;
    private UUID localPlayerID;
    private String currentSessionId;
    private TcpClient tcpClient;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        // 创建统一棋盘面板
        chessBoardPanel = new ChessBoardPanel();
        chessBoardPanel.setMode(ChessBoardPanel.DisplayMode.INTERACTIVE);
        
        // 设置到根容器
        root.setCenter(chessBoardPanel);
        
        // 设置回调
        setupCallbacks();
        
        // 注册到事件监听器
        ClientEventListener listener = ClientEventListener.getInstance();
        listener.setChessboardController2(this);
        this.tcpClient = listener.getTcpClient();
        
        // 获取待启动的对局
        TcpClient.GameSessionInfo pending = listener.getPendingGameStart();
        if (pending != null) {
            initNetworkGame(pending);
            listener.clearPendingGameStart();
            
            // 请求服务器发送最新状态
            if (tcpClient != null && currentSessionId != null) {
                tcpClient.getState(currentSessionId);
            }
        } else {
            showError("没有可用的对局信息");
            Platform.runLater(() -> Main.switchTo(Main.AppScene.GAME_LOBBY));
        }
    }

    private void setupCallbacks() {
        // 走棋回调
        chessBoardPanel.setOnMoveRequest(this::handleLocalMoveRequest);
        
        // 悔棋回调
        chessBoardPanel.setOnUndoRequest(this::handleUndoRequest);
        
        // 求和回调
        chessBoardPanel.setOnDrawRequest(this::handleDrawRequest);
        
        // 认输回调
        chessBoardPanel.setOnResignRequest(this::handleResignRequest);
        
        // 返回大厅按钮
        chessBoardPanel.setPrimaryButtonText("返回大厅");
        chessBoardPanel.setOnPrimaryAction(this::onBackToLobby);
        
        // 历史步骤点击回调
        chessBoardPanel.setOnHistoryStepSelected(this::onHistoryStepSelected);
    }

    // ==================== 对局初始化 ====================

    public void initNetworkGame(TcpClient.GameSessionInfo info) {
        this.currentSessionId = info.sessionId();
        
        UUID myId = Main.getCurrentUser() != null ? Main.getCurrentUser().userID() : null;
        this.localPlayerID = myId;
        
        UUID redPlayerId = parseUUID(info.redPlayerId());
        UUID blackPlayerId = parseUUID(info.blackPlayerId());
        UUID sessionUuid = parseUUID(info.sessionId());
        String redPlayerNameStr = info.redPlayerName();
        String blackPlayerNameStr = info.blackPlayerName();
        
        // 确定初始局面
        FENCode initialFen = Board.INITIAL_CODE;
        List<String> boardHistory = info.boardHistory();
        String fenStr = "";
        if (boardHistory != null && !boardHistory.isEmpty()) {
            fenStr = boardHistory.get(0);
        } else if (info.fenCode() != null && !info.fenCode().isEmpty()) {
            fenStr = info.fenCode();
        }
        try {
            initialFen = new FENCode(fenStr);
        } catch (Exception e) {
            initialFen = Board.INITIAL_CODE;
        }

        // 创建 Session
        this.session = new Session(sessionUuid, redPlayerId, blackPlayerId,
            redPlayerNameStr, blackPlayerNameStr,
            initialFen, info.isRedFirst(), // 使用服务器传来的 isRedFirst
            info.isTimed(), info.durationPerSide(), info.durationPerMove());
        
        // 重放历史走步
        List<TcpClient.MoveInfo> movesHistory = info.movesHistory();
        if (movesHistory != null && !movesHistory.isEmpty()) {
            for (TcpClient.MoveInfo m : movesHistory) {
                session.move(m.fromX(), m.fromY(), m.toX(), m.toY());
            }
        }
        
        // 更新 Panel
        chessBoardPanel.setSession(session);
        chessBoardPanel.setLocalPlayerID(localPlayerID);
        chessBoardPanel.setRedPlayerName(redPlayerNameStr);
        chessBoardPanel.setBlackPlayerName(blackPlayerNameStr);
        chessBoardPanel.highlightCurrentPlayer(redPlayerId, blackPlayerId);
        chessBoardPanel.refreshHistoryFromSession();
        chessBoardPanel.updateInteractiveState();
        
        System.out.println("网络对局已初始化: " + currentSessionId + 
            ", 历史走步: " + (movesHistory != null ? movesHistory.size() : 0));
    }

    // ==================== 本地走棋 ====================

    private void handleLocalMoveRequest(MoveOnBoard move) {
        if (tcpClient != null && currentSessionId != null) {
            tcpClient.move(currentSessionId, 
                move.from.getX(), move.from.getY(), 
                move.to.getX(), move.to.getY());
        } else {
            showError("网络未连接");
        }
    }

    // ==================== 服务器事件处理 ====================

    public void handleRemoteMove(TcpClient.Move move) {
        Platform.runLater(() -> {
            if (session == null) return;
            
            var m = move.move();
            Location from = new Location(m.fromX(), m.fromY());
            Location to = new Location(m.toX(), m.toY());
            
            PieceOnBoard pob = session.getBoard().at(from);
            if (pob != null) {
                MoveOnBoard mob = new MoveOnBoard(pob, to);
                session.move(mob);
                
                // 刷新面板
                chessBoardPanel.getGamePane().setBoard(session.getBoard());
                chessBoardPanel.updateInteractiveState();
                chessBoardPanel.refreshHistoryFromSession();
                
                if (move.isCheck()) {
                    chessBoardPanel.getGamePane().showCheckAnimation(session.getCurrentSide());
                }
                
                if (move.verdict() != null && !move.verdict().isEmpty()) {
                    handleVerdictFromServer(move.verdict());
                }
            }
        });
    }

    private void handleVerdictFromServer(String verdict) {
        switch (verdict) {
            case "CHECKMATE" -> showGameOver("将死！", session.getCurrentSide().opposite());
            case "STALEMATE" -> showGameOver("困毙！", session.getCurrentSide().opposite());
            case "DRAW" -> showGameOver("和棋", null);
            default -> {}
        }
    }

    public void handleRemoteUndo(TcpClient.Undo undo) {
        Platform.runLater(() -> {
            if (session == null) return;
            
            String fenCode = undo.fenCode();
            int undoSteps = undo.undoSteps();
            
            if (fenCode != null && !fenCode.isEmpty() && undoSteps > 0) {
                FENCode fen = new FENCode(fenCode);
                session.undoExternal(undoSteps, fen);
            }
            
            chessBoardPanel.getGamePane().setBoard(session.getBoard());
            chessBoardPanel.updateInteractiveState();
            chessBoardPanel.refreshHistoryFromSession();
            
            String undoPlayerId = undo.playerId();
            boolean isSelfUndo = localPlayerID != null && localPlayerID.toString().equals(undoPlayerId);
            if (isSelfUndo) {
                showInfo("悔棋成功。");
            } else {
                showInfo("对方悔棋。");
            }
        });
    }

    public void syncGameState(TcpClient.GameSessionInfo state) {
        Platform.runLater(() -> {
            // 完全重新初始化对局状态
            initNetworkGame(state);
        });
    }

    // ==================== 工具按钮处理 ====================

    private void handleUndoRequest() {
        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), "确认悔棋", "确定要悔棋吗？");
        if (confirm && tcpClient != null && currentSessionId != null) {
            tcpClient.undo(currentSessionId);
        }
    }

    private void handleDrawRequest() {
        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), "请求和棋", "向对手发送和棋请求？");
        if (confirm && tcpClient != null && currentSessionId != null) {
            tcpClient.requestDraw(currentSessionId);
        }
    }

    private void handleResignRequest() {
        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), "确认认输", "确定要认输吗？");
        if (confirm && tcpClient != null && currentSessionId != null) {
            tcpClient.resign(currentSessionId);
        }
    }

    private void onBackToLobby() {
        Main.switchTo(Main.AppScene.GAME_LOBBY);
    }

    private void onHistoryStepSelected(int stepIndex) {
        if (session == null) return;
        
        List<FENCode> boardHistory = session.getBoardHistory();
        List<MoveOnBoardNotated> moves = session.getMovesHistory();
        int historyIndex = stepIndex + 1;
        
        if (historyIndex < 0 || historyIndex >= boardHistory.size()) {
            return;
        }
        
        FENCode fen = boardHistory.get(historyIndex);
        chessBoardPanel.getGamePane().setBoard(fen);
        
        // 如果查看的是最后一步，恢复可操作状态
        if (stepIndex == moves.size() - 1) {
            chessBoardPanel.getGamePane().setBoard(session.getBoard());
            chessBoardPanel.updateInteractiveState();
        } else {
            chessBoardPanel.getGamePane().setInteractive(false);
        }
    }

    // ==================== 游戏结束处理 ====================

    private void showGameOver(String message, Side winner) {
        Platform.runLater(() -> {
            String resultText;
            if (winner == null) {
                resultText = "长打，或者双方和棋。";
            } else {
                resultText = (winner == Side.RED ? "红方" : "黑方") + "获胜";
            }
            
            ModernDialog.builder()
                .owner(Main.getPrimaryStage())
                .type(ModernDialog.DialogType.INFO)
                .title("对局结束")
                .message(message + "\n\n" + resultText)
                .primaryText("返回大厅")
                .largeText(true)
                .onConfirm(() -> Main.switchTo(Main.AppScene.GAME_LOBBY))
                .show();
            
            chessBoardPanel.disableAllButtons();
            chessBoardPanel.getGamePane().disableInteraction();
        });
    }

    public void handleDrawAccepted() {
        showGameOver("双方同意和棋", null);
    }

    public void handleResignReceived(String resignPlayerId, String winnerId) {
        Platform.runLater(() -> {
            if (session == null || localPlayerID == null) return;
            
            boolean iResigned = localPlayerID.toString().equals(resignPlayerId);
            
            Side winnerSide;
            if (winnerId != null && winnerId.equals(session.getRedPlayerID().toString())) {
                winnerSide = Side.RED;
            } else {
                winnerSide = Side.BLACK;
            }
            
            if (iResigned) {
                showGameOver("您已认输", winnerSide);
            } else {
                showGameOver("对方认输", winnerSide);
            }
        });
    }

    public void onGameEnded() {
        Platform.runLater(() -> {
            chessBoardPanel.disableAllButtons();
            chessBoardPanel.getGamePane().disableInteraction();
        });
    }

    // ==================== 辅助方法 ====================

    private UUID parseUUID(String str) {
        try {
            return str != null ? UUID.fromString(str) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void showInfo(String message) {
        Platform.runLater(() -> ModernDialog.showInfo(Main.getPrimaryStage(), "提示", message));
    }

    private void showError(String message) {
        Platform.runLater(() -> ModernDialog.showError(Main.getPrimaryStage(), "错误", message));
    }
}
