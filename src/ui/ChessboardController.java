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
import ui.components.GamePane;

import java.net.URL;
import java.util.*;

public class ChessboardController implements Initializable {

    // ==================== FXML 绑定 ====================
    
    @FXML private StackPane boardContainer;
    @FXML private VBox historyRows;
    @FXML private ScrollPane historyScrollPane;
    @FXML private Button undoButton;
    @FXML private Button drawButton;
    @FXML private Button resignButton;
    @FXML private Label historyTitle;
    @FXML private HBox toolButtonsContainer;
    @FXML private Button btnBackToLobby;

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
        boardContainer.getChildren().add(gamePane);
        
        gamePane.setOnMoveRequest(this::handleLocalMoveRequest);
        
        setupEventHandlers();
        
        ClientEventListener listener = ClientEventListener.getInstance();
        listener.setChessboardController(this);
        this.tcpClient = listener.getTcpClient();
        
        TcpClient.GameSessionInfo pending = listener.getPendingGameStart();
        if (pending != null) {
            initNetworkGame(pending);
            listener.clearPendingGameStart();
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
        
        String fenCode = info.fenCode();
        FENCode fen = (fenCode != null && !fenCode.isEmpty()) 
            ? new FENCode(fenCode) 
            : Board.INITIAL_CODE;
        
        this.session = new Session(redPlayerId, blackPlayerId, fen, 
            info.isTimed(), info.durationPerSide(), info.durationPerMove());
        
        gamePane.setBoard(session.getBoard());
        updateInteractiveState();
        refreshHistoryFromModel();
        
        System.out.println("网络对局已初始化: " + currentSessionId);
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
                    gamePane.showCheckAnimation(session.getCurrentSide().opposite());
                }
                
                if (move.verdict() != null && !move.verdict().isEmpty()) {
                    handleVerdictFromServer(move.verdict());
                }
            }
        });
    }

    private void handleVerdictFromServer(String verdict) {
        switch (verdict) {
            case "CHECKMATE" -> showGameOver("将死！", session.getCurrentSide());
            case "STALEMATE" -> showGameOver("困毙！", session.getCurrentSide());
            case "DRAW" -> showGameOver("和棋", null);
            default -> {}
        }
    }

    public void handleRemoteUndo(TcpClient.Undo undo) {
        Platform.runLater(() -> {
            if (session == null) return;
            
            String fenCode = undo.fenCode();
            if (fenCode != null && !fenCode.isEmpty()) {
                FENCode fen = new FENCode(fenCode);
                fen.decodeToBoard(session.getBoard());
            }
            
            gamePane.setBoard(session.getBoard());
            updateInteractiveState();
            refreshHistoryFromModel();
            showInfo("对方悔棋。");
        });
    }

    public void syncGameState(TcpClient.GameSessionInfo state) {
        Platform.runLater(() -> {
            this.currentSessionId = state.sessionId();
            
            String fenCode = state.fenCode();
            if (fenCode != null && !fenCode.isEmpty() && session != null) {
                FENCode fen = new FENCode(fenCode);
                fen.decodeToBoard(session.getBoard());
                gamePane.setBoard(session.getBoard());
            }
            
            updateInteractiveState();
            refreshHistoryFromModel();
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
        });
    }

    private HBox createHistoryRow(List<MoveOnBoardNotated> moves, int round) {
        HBox row = new HBox(5);
        row.getStyleClass().add("history-row");
        
        Label roundLabel = new Label((round + 1) + ".");
        roundLabel.getStyleClass().add("round-number");
        roundLabel.setMinWidth(30);
        row.getChildren().add(roundLabel);
        
        int redIndex = round * 2;
        if (redIndex < moves.size()) {
            Button redBtn = createMoveButton(moves.get(redIndex), redIndex, true);
            row.getChildren().add(redBtn);
            moveButtonList.add(redBtn);
        }
        
        int blackIndex = round * 2 + 1;
        if (blackIndex < moves.size()) {
            Button blackBtn = createMoveButton(moves.get(blackIndex), blackIndex, false);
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
        int historyIndex = stepIndex + 1;
        
        if (historyIndex < 0 || historyIndex >= boardHistory.size()) {
            return;
        }
        
        FENCode fen = boardHistory.get(historyIndex);
        gamePane.setBoard(fen);
        gamePane.setInteractive(false);
    }

    // ==================== 游戏结束处理 ====================

    private void showGameOver(String message, Side winner) {
        Platform.runLater(() -> {
            String winnerText = winner == Side.RED ? "红方获胜" : "黑方获胜";
            ModernDialog.showInfoLarge(Main.getPrimaryStage(), "游戏结束", 
                message + "\n\n" + winnerText);
            disableAllButtons();
            gamePane.disableInteraction();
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
