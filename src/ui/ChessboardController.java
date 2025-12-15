package ui;

import client.TcpClient;
import core.*;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import session.Session;
import ui.components.AspectRatioPane;
import ui.components.GamePane;
import ui.components.ModernDialog;

import java.net.URL;
import java.util.*;

public class ChessboardController implements Initializable {

    // ==================== FXML 绑定 ====================
    
    @FXML private StackPane boardContainer;
    @FXML private Label statusBanner;
    @FXML private VBox historyRows;
    @FXML private ScrollPane historyScrollPane;
    @FXML private Button undoButton;
    @FXML private Button drawButton;
    @FXML private Button resignButton;
    @FXML private Label historyTitle;
    @FXML private HBox toolButtonsContainer;
    @FXML private Button btnBackToLobby;
    
    // 玩家信息面板
    @FXML private VBox blackPlayerPanel;
    @FXML private Label blackPlayerName;
    @FXML private Label blackPlayerStatus;
    @FXML private VBox redPlayerPanel;
    @FXML private Label redPlayerName;
    @FXML private Label redPlayerStatus;

    // ==================== 核心组件 ====================
    
    private GamePane gamePane;
    private Session session;
    private final List<Button> moveButtonList = new ArrayList<>();
    private int currentViewingStep = -1;

    // ==================== 网络相关 ====================
    
    private UUID localPlayerID;
    private String currentSessionId;
    private TcpClient tcpClient;

    // ==================== 初始化 ====================

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        gamePane = new GamePane();
        
        // 使用 AspectRatioPane 包装 GamePane，保持 9:10 宽高比
        AspectRatioPane aspectPane = new AspectRatioPane(0.9); // 宽:高 = 9:10
        aspectPane.getChildren().add(gamePane);
        boardContainer.getChildren().add(aspectPane);
        
        gamePane.setOnMoveRequest(this::handleLocalMoveRequest);
        
        setupEventHandlers();
        
        ClientEventListener listener = ClientEventListener.getInstance();
        listener.setChessboardController(this);
        this.tcpClient = listener.getTcpClient();
        
        TcpClient.GameSessionInfo pending = listener.getPendingGameStart();
        if (pending != null) {
            initNetworkGame(pending);
            listener.clearPendingGameStart();
            
            // 请求服务器发送最新状态，确保走步历史同步
            if (tcpClient != null && currentSessionId != null) {
                tcpClient.getState(currentSessionId);
            }
        } else {
            showError("没有可用的对局信息");
            Platform.runLater(() -> Main.switchTo(Main.AppScene.GAME_LOBBY));
        }
    }

    private void setupEventHandlers() {
        if (undoButton != null) undoButton.setOnAction(e -> handleUndoRequest());
        if (drawButton != null) drawButton.setOnAction(e -> handleDrawRequest());
        if (resignButton != null) resignButton.setOnAction(e -> handleResignRequest());
        if (btnBackToLobby != null) btnBackToLobby.setOnAction(e -> onBackToLobby());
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
        
        // 更新玩家信息面板
        updatePlayerPanels(redPlayerNameStr, blackPlayerNameStr, myId, redPlayerId, blackPlayerId);
        
        // 确定初始局面：优先使用 boardHistory[0]，否则使用 fenCode，最后使用默认
        FENCode initialFen = Board.INITIAL_CODE;
        List<String> boardHistory = info.boardHistory();
        String fenStr = "";
        if (boardHistory != null && !boardHistory.isEmpty())
            fenStr = boardHistory.get(0);
        else if (info.fenCode() != null && !info.fenCode().isEmpty())
            fenStr = info.fenCode();
        try {
            initialFen = new FENCode(fenStr);
        } catch (Exception e) {
            initialFen = Board.INITIAL_CODE;
        }

        this.session = new Session(sessionUuid, redPlayerId, blackPlayerId,
            redPlayerNameStr, blackPlayerNameStr,
            initialFen, info.isRedFirst(), // 使用服务器传来的 isRedFirst
            info.isTimed(), info.durationPerSide(), info.durationPerMove());
        
        // 重放历史走步，正确构建 movesHistory
        List<TcpClient.MoveInfo> movesHistory = info.movesHistory();
        if (movesHistory != null && !movesHistory.isEmpty()) {
            for (TcpClient.MoveInfo m : movesHistory) {
                session.move(m.fromX(), m.fromY(), m.toX(), m.toY());
            }
        }
        
        gamePane.setBoard(session.getBoard());
        updateInteractiveState();
        refreshHistoryFromModel();
        
        System.out.println("网络对局已初始化: " + currentSessionId + ", 历史走步: " + (movesHistory != null ? movesHistory.size() : 0));
    }
    
    private void updatePlayerPanels(String redName, String blackName, 
                                    UUID myId, UUID redPlayerId, UUID blackPlayerId) {
        if (redPlayerName != null) {
            redPlayerName.setText(redName != null ? redName : "等待玩家...");
        }
        if (blackPlayerName != null) {
            blackPlayerName.setText(blackName != null ? blackName : "等待玩家...");
        }
        
        // 标记当前玩家
        boolean isRed = myId != null && myId.equals(redPlayerId);
        boolean isBlack = myId != null && myId.equals(blackPlayerId);
        
        if (redPlayerStatus != null) {
            redPlayerStatus.setText(isRed ? "（您）" : "");
        }
        if (blackPlayerStatus != null) {
            blackPlayerStatus.setText(isBlack ? "（您）" : "");
        }
        
        // 高亮当前玩家的面板
        if (redPlayerPanel != null) {
            redPlayerPanel.getStyleClass().remove("current-player");
            if (isRed) redPlayerPanel.getStyleClass().add("current-player");
        }
        if (blackPlayerPanel != null) {
            blackPlayerPanel.getStyleClass().remove("current-player");
            if (isBlack) blackPlayerPanel.getStyleClass().add("current-player");
        }
    }
    
    /** 更新当前回合显示 */
    public void updateTurnDisplay() {
        if (session == null) return;
        
        Side currentSide = session.getCurrentSide();
        boolean isRedTurn = currentSide == Side.RED;
        
        // 更新状态横幅
        updateStatusBanner(currentSide);
        
        // 高亮当前回合玩家
        if (redPlayerPanel != null) {
            if (isRedTurn) {
                redPlayerPanel.getStyleClass().add("active-turn");
            } else {
                redPlayerPanel.getStyleClass().remove("active-turn");
            }
        }
        if (blackPlayerPanel != null) {
            if (!isRedTurn) {
                blackPlayerPanel.getStyleClass().add("active-turn");
            } else {
                blackPlayerPanel.getStyleClass().remove("active-turn");
            }
        }
    }
    
    /** 更新状态横幅 */
    private void updateStatusBanner(Side currentSide) {
        if (statusBanner == null || gamePane == null) return;
        
        String statusText;
        String sideName = currentSide == Side.RED ? "红方" : "黑方";
        
        // 检查当前走棋方的状态
        if (gamePane.isCheckmate(currentSide)) {
            statusText = sideName + "被将死";
        } else if (gamePane.isStalemate(currentSide)) {
            statusText = sideName + "被困毙";
        } else if (gamePane.isKingInCheck(currentSide)) {
            statusText = sideName + "应将";
        } else if (gamePane.isKingInCheck(currentSide.opposite())) {
            // 对方将军状态（刚走完的一步将军了对方）
            statusText = (currentSide == Side.RED ? "黑方" : "红方") + "将军";
        } else {
            statusText = sideName + "走棋";
        }
        
        statusBanner.setText(statusText);
    }

    private UUID parseUUID(String str) {
        try {
            return str != null ? UUID.fromString(str) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private void updateInteractiveState() {
        if (session == null || localPlayerID == null) {
            gamePane.setInteractive(false);
            return;
        }
        
        boolean isMyTurn = session.getCurrentPlayerID().equals(localPlayerID);
        Side mySide = localPlayerID.equals(session.getRedPlayerID()) ? Side.RED : Side.BLACK;
        
        gamePane.setInteractive(isMyTurn, mySide);
    }

    // ==================== 本地走棋请求处理 ====================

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
                
                gamePane.setBoard(session.getBoard());
                updateInteractiveState();
                refreshHistoryFromModel();
                playMoveSound();
                
                if (move.isCheck()) {
                    gamePane.showCheckAnimation(session.getCurrentSide());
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
                // 使用 Session 的 undoExternal 方法同步悔棋状态
                FENCode fen = new FENCode(fenCode);
                session.undoExternal(undoSteps, fen);
            }
            
            gamePane.setBoard(session.getBoard());
            updateInteractiveState();
            refreshHistoryFromModel();
            
            // 判断是己方悔棋还是对方悔棋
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
            // 完全重新初始化对局状态，确保历史走步同步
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

    @FXML
    private void onBackToLobby() {
        Main.switchTo(Main.AppScene.GAME_LOBBY);
    }

    // ==================== 历史记录 ====================

    private void refreshHistoryFromModel() {
        if (session == null || historyRows == null) return;
        
        Platform.runLater(() -> {
            historyRows.getChildren().clear();
            moveButtonList.clear();
            
            List<MoveOnBoardNotated> moves = session.getMovesHistory();
            
            for (int round = 0; round < (moves.size() + 1) / 2; round++) {
                HBox row = createHistoryRow(moves, round);
                historyRows.getChildren().add(row);
            }
            
            currentViewingStep = moves.size() - 1;
            if (currentViewingStep >= 0) {
                updateMoveButtonSelection(currentViewingStep);
            }
            
            if (historyScrollPane != null) {
                historyScrollPane.setVvalue(1.0);
            }
            
            // 更新当前回合显示
            updateTurnDisplay();
        });
    }

    private HBox createHistoryRow(List<MoveOnBoardNotated> moves, int round) {
        HBox row = new HBox(5);
        row.getStyleClass().add("history-row");
        
        Label roundLabel = new Label((round + 1) + ".");
        roundLabel.getStyleClass().add("round-number");
        roundLabel.setMinWidth(35);
        row.getChildren().add(roundLabel);
        
        int redIndex = round * 2;
        if (redIndex < moves.size()) {
            Button redBtn = createMoveButton(moves.get(redIndex), redIndex, true);
            redBtn.setMinWidth(105);
            row.getChildren().add(redBtn);
            moveButtonList.add(redBtn);
        }
        
        int blackIndex = round * 2 + 1;
        if (blackIndex < moves.size()) {
            Button blackBtn = createMoveButton(moves.get(blackIndex), blackIndex, false);
            blackBtn.setMinWidth(105);
            row.getChildren().add(blackBtn);
            moveButtonList.add(blackBtn);
        } else if (redIndex < moves.size()) {
            Region placeholder = new Region();
            placeholder.getStyleClass().add("move-placeholder");
            placeholder.setMinWidth(85);
            row.getChildren().add(placeholder);
        }
        
        return row;
    }

    private Button createMoveButton(MoveOnBoardNotated move, int stepIndex, boolean isRed) {
        Button btn = new Button(move.getNotationChn());
        btn.getStyleClass().add("move-button");
        btn.getStyleClass().add(isRed ? "red" : "black");
        btn.setUserData(stepIndex);
        
        btn.setOnAction(e -> {
            currentViewingStep = stepIndex;
            jumpToHistoryStep(stepIndex);
            updateMoveButtonSelection(stepIndex);
        });
        
        return btn;
    }

    private void updateMoveButtonSelection(int selectedStep) {
        for (Button btn : moveButtonList) {
            int step = (int) btn.getUserData();
            if (step == selectedStep) {
                if (!btn.getStyleClass().contains("selected")) {
                    btn.getStyleClass().add("selected");
                }
            } else {
                btn.getStyleClass().remove("selected");
            }
        }
    }

    private void jumpToHistoryStep(int stepIndex) {
        if (session == null) return;
        
        List<FENCode> boardHistory = session.getBoardHistory();
        List<MoveOnBoardNotated> moves = session.getMovesHistory();
        int historyIndex = stepIndex + 1;
        
        if (historyIndex < 0 || historyIndex >= boardHistory.size()) {
            return;
        }
        
        FENCode fen = boardHistory.get(historyIndex);
        gamePane.setBoard(fen);
        
        // 如果查看的是最后一步（当前局面），恢复可操作状态
        if (stepIndex == moves.size() - 1) {
            // 恢复到当前真实局面
            gamePane.setBoard(session.getBoard());
            updateInteractiveState();
        } else {
            // 查看历史局面，设置为只读
            gamePane.setInteractive(false);
        }
    }

    // ==================== 游戏结束处理 ====================

    private void showGameOver(String message, Side winner) {
        Platform.runLater(() -> {
            String resultText;
            if (winner == null) {
                resultText = "双方和棋";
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
            
            disableAllButtons();
            gamePane.disableInteraction();
        });
    }

    /** 处理和棋接受事件 */
    public void handleDrawAccepted() {
        showGameOver("双方同意和棋", null);
    }

    /** 处理认输事件 */
    public void handleResignReceived(String resignPlayerId, String winnerId) {
        Platform.runLater(() -> {
            if (session == null || localPlayerID == null) return;
            
            // 判断是否是自己认输
            boolean iResigned = localPlayerID.toString().equals(resignPlayerId);
            
            // 获取获胜方
            Side winnerSide;
            String winnerIdStr = winnerId;
            if (winnerIdStr != null && winnerIdStr.equals(session.getRedPlayerID().toString())) {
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

    private void disableAllButtons() {
        if (undoButton != null) undoButton.setDisable(true);
        if (drawButton != null) drawButton.setDisable(true);
        if (resignButton != null) resignButton.setDisable(true);
    }

    public void onGameEnded() {
        Platform.runLater(() -> {
            disableAllButtons();
            gamePane.disableInteraction();
        });
    }

    // ==================== 辅助方法 ====================

    private boolean isCurrentPlayerTurn() {
        if (session == null || localPlayerID == null) return false;
        return session.getCurrentPlayerID().equals(localPlayerID);
    }

    private void showInfo(String message) {
        Platform.runLater(() -> ModernDialog.showInfo(Main.getPrimaryStage(), "提示", message));
    }

    private void showWarning(String message) {
        Platform.runLater(() -> ModernDialog.showInfo(Main.getPrimaryStage(), "警告", message));
    }

    private void showError(String message) {
        Platform.runLater(() -> ModernDialog.showError(Main.getPrimaryStage(), "错误", message));
    }

    private void playMoveSound() {
        try {

        } catch (Exception e) {
            // 音效未配置，静默处理
        }
    }
}
