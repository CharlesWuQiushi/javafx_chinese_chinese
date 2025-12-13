package ui;

import client.HttpsClient;
import client.TcpClient;
import core.*;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.media.Media;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.effect.DropShadow;
import javafx.util.Duration;
import session.Session;

import java.net.URL;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class ChessboardController implements Initializable {

    // FXML 绑定
    @FXML private AnchorPane boardPane;
    @FXML private ImageView boardBackground;
    @FXML private VBox historyRows;
    @FXML private ScrollPane historyScrollPane;
    @FXML private Button undoButton;
    @FXML private Button drawButton;
    @FXML private Button resignButton;

    // FXML 绑定 - 回放模式相关
    @FXML private Label historyTitle;
    @FXML private HBox replayNavButtons;
    @FXML private Button btnFirst;
    @FXML private Button btnPrev;
    @FXML private Label replayProgress;
    @FXML private Button btnNext;
    @FXML private Button btnLast;
    @FXML private HBox toolButtonsContainer;
    @FXML private Button btnBackToLobby;

    // 游戏状态
    private Session session;
    private boolean isAnimating = false;
    private final Map<Location, ImageView> pieceViews = new ConcurrentHashMap<>();
    private final List<Button> moveButtonList = new ArrayList<>();
    private int currentViewingStep = -1;  // 当前查看的步数，-1 表示最新

    private UUID localPlayerID;
    private boolean isNetworkMode = false;
    private MoveOnBoard currentMove = null;

    // 棋盘尺寸
    private static final int BOARD_WIDTH = 600;
    private static final int BOARD_HEIGHT = 700;
    private static final int CELL_WIDTH = BOARD_WIDTH / 9;
    private static final int CELL_HEIGHT = BOARD_HEIGHT / 10;

    // 网络层接口
    private GameClient gameClient;
    private String currentSessionId;
    private TcpClient tcpClient;

    // ==================== 回放模式（静态配置） ====================
    
    private static boolean replayModeEnabled = false;
    private static HttpsClient.SessionSummary replaySession = null;
    private static List<HttpsClient.ActionRecord> replayActions = null;

    public static void setReplayMode(HttpsClient.SessionSummary session, 
                                     List<HttpsClient.ActionRecord> actions) {
        replayModeEnabled = true;
        replaySession = session;
        replayActions = actions;
    }

    public static void clearReplayMode() {
        replayModeEnabled = false;
        replaySession = null;
        replayActions = null;
    }

    // 实例字段
    private boolean isReplayMode = false;
    private List<HttpsClient.ActionRecord> currentReplayActions;
    private int replayIndex = 0;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupBoardBackground();
        setupEventHandlers();
        
        if (replayModeEnabled) {
            initReplayMode();
            clearReplayMode();
        } else {
            setupNetworkLayer();
            
            ClientEventListener listener = ClientEventListener.getInstance();
            listener.setChessboardController(this);
            
            TcpClient.GameStartInfo pending = listener.getPendingGameStart();
            if (pending != null) {
                initNetworkGame(pending, listener.getTcpClient());
                listener.clearPendingGameStart();
            } else {
                // 没有网络游戏时，初始化本地演示模式
                initLocalDemoMode();
            }
        }
    }

    /**
     * 设置棋盘背景图片
     */
    private void setupBoardBackground() {
        try {
            Image boardImage = new Image("/img/board_new.png");
            boardBackground.setImage(boardImage);
            boardBackground.setFitWidth(BOARD_WIDTH);
            boardBackground.setFitHeight(BOARD_HEIGHT);
            boardBackground.setPreserveRatio(false);
        } catch (Exception e) {
            System.err.println("⚠️ 无法加载棋盘背景图片: " + e.getMessage());
        }
    }

    /**
     * 设置工具按钮事件处理器
     */
    private void setupEventHandlers() {
        if (undoButton != null) undoButton.setOnAction(e -> handleUndoRequest());
        if (drawButton != null) drawButton.setOnAction(e -> handleDrawRequest());
        if (resignButton != null) resignButton.setOnAction(e -> handleResignRequest());
    }

    private void setupNetworkLayer() {
        this.gameClient = new LocalGameClient();
    }

    public void setGameClient(GameClient client) {
        this.gameClient = client;
        this.isNetworkMode = true;
    }

    public void setSession(Session session, UUID localPlayerID) {
        this.session = session;
        this.localPlayerID = localPlayerID;
        refreshBoardFromModel();
        refreshHistoryFromModel();

        if (isNetworkMode && gameClient instanceof NetworkGameClient) {
            ((NetworkGameClient) gameClient).addStateListener(newState -> {
                Platform.runLater(() -> {
                    this.session = newState;
                    refreshBoardFromModel();
                    refreshHistoryFromModel();
                });
            });
        }
    }

    public void initNetworkGame(TcpClient.GameSessionInfo info, TcpClient client) {
        this.currentSessionId = info.sessionId();
        this.tcpClient = client;
        this.isNetworkMode = true;
        
        // 获取当前用户 ID
        UUID myId = Main.getCurrentUser() != null ? Main.getCurrentUser().userID() : null;
        
        // 解析玩家 ID
        UUID redPlayerId = parseUUID(info.redPlayerId());
        UUID blackPlayerId = parseUUID(info.blackPlayerId());
        
        // 确定本地玩家 ID
        this.localPlayerID = myId;
        
        // 根据 fenCode 初始化棋盘
        String fenCode = info.fenCode();
        FENCode fen = (fenCode != null && !fenCode.isEmpty()) 
            ? new FENCode(fenCode) 
            : Board.INITIAL_CODE;
        
        // 创建 Session
        this.session = new Session(redPlayerId, blackPlayerId, fen, 
            info.isTimed(), info.durationPerSide(), info.durationPerMove());
        
        // 切换到网络客户端
        this.gameClient = new NetworkGameClient();
        
        refreshBoardFromModel();
        refreshHistoryFromModel();
    }

    private UUID parseUUID(String str) {
        try {
            return str != null ? UUID.fromString(str) : null;
        } catch (Exception e) {
            return null;
        }
    }

    public void handleRemoteMove(TcpClient.Move move) {
        Platform.runLater(() -> {
            if (session == null) return;
            
            // 根据服务器返回的坐标获取棋子
            var m = move.move();
            Location from = new Location(m.fromX(), m.fromY());
            Location to = new Location(m.toX(), m.toY());
            
            PieceOnBoard pob = session.getBoard().at(from);
            if (pob != null) {
                // 执行走棋
                MoveOnBoard mob = new MoveOnBoard(pob, to);
                MoveOnBoardNotated result = session.move(mob);
                
                // 刷新界面
                refreshBoardFromModel();
                refreshHistoryFromModel();
                
                // 检查特殊状态
                if (move.isCheck()) {
                    showCheckAnimation(session.getCurrentSide().opposite());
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
            
            // 根据服务器返回的 fenCode 恢复棋盘状态
            String fenCode = undo.fenCode();
            if (fenCode != null && !fenCode.isEmpty()) {
                FENCode fen = new FENCode(fenCode);
                fen.decodeToBoard(session.getBoard());
            }
            
            refreshBoardFromModel();
            refreshHistoryFromModel();
            showInfo("对方进行了悔棋");
        });
    }

    public void syncGameState(TcpClient.GameSessionInfo state) {
        Platform.runLater(() -> {
            this.currentSessionId = state.sessionId();
            
            // 如果有 fenCode，同步棋盘状态
            String fenCode = state.fenCode();
            if (fenCode != null && !fenCode.isEmpty() && session != null) {
                FENCode fen = new FENCode(fenCode);
                fen.decodeToBoard(session.getBoard());
            }
            
            refreshBoardFromModel();
            refreshHistoryFromModel();
        });
    }

    // ==================== 核心功能 ====================

    public void refreshBoardFromModel() {
        if (session == null || isAnimating) return;

        Platform.runLater(() -> {
            pieceViews.clear();
            boardPane.getChildren().clear();
            boardPane.getChildren().add(boardBackground);

            Board board = session.getBoard();
            Side currentSide = session.getCurrentSide();

            for (int x = 0; x < Board.WIDTH; x++) {
                for (int y = 0; y < Board.HEIGHT; y++) {
                    PieceOnBoard pob = board.at(x, y);
                    if (pob != null && pob.isAlive()) {
                        ImageView pieceView = createPieceView(pob, currentSide);
                        
                        // 计算居中位置
                        double offsetX = (CELL_WIDTH - pieceView.getFitWidth()) / 2;
                        double offsetY = (CELL_HEIGHT - pieceView.getFitHeight()) / 2;
                        Location loc = pob.getLocation();
                        pieceView.setLayoutX(loc.getX() * CELL_WIDTH + offsetX);
                        pieceView.setLayoutY(loc.getY() * CELL_HEIGHT + offsetY);
                        
                        pieceViews.put(new Location(x, y), pieceView);
                        boardPane.getChildren().add(pieceView);

                        if (isKingInCheck(pob)) {
                            highlightKingInCheck(pob);
                        }
                    }
                }
            }
        });
    }

    private boolean isKingInCheck(PieceOnBoard pob) {
        if (!(pob.getPieceT() == General.$)) return false;

        Board board = session.getBoard();
        Side side = pob.getSide();
        Side opponentSide = side.opposite();
        ArrayList<PieceOnBoard> opponentPieces = board.getOnBoardPieces(opponentSide);

        for (PieceOnBoard opponent : opponentPieces) {
            ArrayList<MoveOnBoard> legalMoves = opponent.legalMoves();
            for (MoveOnBoard move : legalMoves) {
                if (move.to.equals(pob.getLocation())) {
                    return true;
                }
            }
        }
        return false;
    }

    private void highlightKingInCheck(PieceOnBoard king) {
        ImageView kingView = pieceViews.get(king.getLocation());
        if (kingView != null) {
            DropShadow redGlow = new DropShadow();
            redGlow.setColor(Color.RED);
            redGlow.setRadius(15);
            redGlow.setSpread(0.5);
            kingView.setEffect(redGlow);
        }
    }

    private ImageView createPieceView(PieceOnBoard pob, Side currentSide) {
        ResID resId = getResId(pob);
        Image image = ResourcesManager.getInstance().getImage(resId);

        ImageView view = new ImageView(image);
        view.setFitWidth(CELL_WIDTH * 0.8);
        view.setFitHeight(CELL_HEIGHT * 0.8);
        view.getStyleClass().add("chess-piece");

        view.setOnMouseClicked(e -> {
            if (isAnimating || isReplayMode) return;
            if (isNetworkMode && !isCurrentPlayerTurn()) return;
            handlePieceClick(pob, view);
        });

        if (pob.getSide() == currentSide && !isNetworkMode && !isReplayMode) {
            DropShadow glow = new DropShadow();
            glow.setColor(Color.GOLD);
            glow.setRadius(8);
            view.setEffect(glow);
        }

        return view;
    }

    private ResID getResId(PieceOnBoard pob) {
        if (pob == null) return ResID.rG;

        String className = pob.getClass().getSimpleName();
        Side side = pob.getSide();
        boolean isRed = side == Side.RED;

        if (className.contains("General")) return isRed ? ResID.rG : ResID.bG;
        if (className.contains("Advisor")) return isRed ? ResID.rA : ResID.bA;
        if (className.contains("Elephant")) return isRed ? ResID.rB : ResID.bB;
        if (className.contains("Horse")) return isRed ? ResID.rD : ResID.bD;
        if (className.contains("Chariot")) return isRed ? ResID.rE : ResID.bE;
        if (className.contains("Cannon")) return isRed ? ResID.rF : ResID.bF;
        if (className.contains("Soldier")) return isRed ? ResID.rC : ResID.bC;
        return isRed ? ResID.rG : ResID.bG;
    }

    // ==================== 交互逻辑 ====================

    private void handlePieceClick(PieceOnBoard pob, ImageView view) {
        if (isReplayMode) {
            showInfo("回放模式下无法移动棋子");
            return;
        }

        if (!isCurrentPlayerTurn()) {
            showWarning("不是你的回合");
            return;
        }

        Side currentSide = session.getCurrentSide();
        if (pob.getSide() != currentSide) {
            showWarning("只能移动己方棋子");
            return;
        }

        clearSelectionAndIndicators();
        view.getStyleClass().add("selected");
        showLegalMoves(pob);
        setupTargetClickHandler(pob);
    }

    private void showLegalMoves(PieceOnBoard pob) {
        ArrayList<MoveOnBoard> legalMoves = pob.legalMoves();

        for (MoveOnBoard move : legalMoves) {
            Location to = move.to;
            Circle indicator = new Circle(12);
            indicator.getStyleClass().add("legal-move-indicator");
            
            if (session.getBoard().at(to) != null) {
                indicator.setFill(Color.rgb(220, 53, 69, 0.7));
            } else {
                indicator.setFill(Color.rgb(76, 175, 80, 0.6));
            }
            
            double centerX = to.getX() * CELL_WIDTH + CELL_WIDTH / 2.0;
            double centerY = to.getY() * CELL_HEIGHT + CELL_HEIGHT / 2.0;
            indicator.setLayoutX(centerX);
            indicator.setLayoutY(centerY);
            
            boardPane.getChildren().add(indicator);
        }
    }

    private void setupTargetClickHandler(PieceOnBoard fromPiece) {
        boardPane.setOnMouseClicked(e -> {
            double clickX = e.getX();
            double clickY = e.getY();
            
            int targetX = (int) (clickX / CELL_WIDTH);
            int targetY = (int) (clickY / CELL_HEIGHT);
            
            if (targetX < 0 || targetX >= Board.WIDTH || targetY < 0 || targetY >= Board.HEIGHT) {
                clearSelectionAndIndicators();
                return;
            }
            
            Location targetLoc = new Location(targetX, targetY);
            
            ArrayList<MoveOnBoard> legalMoves = fromPiece.legalMoves();
            MoveOnBoard validMove = null;
            for (MoveOnBoard move : legalMoves) {
                if (move.to.equals(targetLoc)) {
                    validMove = move;
                    break;
                }
            }
            
            if (validMove != null) {
                executeMove(validMove);
            } else {
                PieceOnBoard clickedPiece = session.getBoard().at(targetLoc);
                if (clickedPiece != null && clickedPiece.getSide() == session.getCurrentSide()) {
                    clearSelectionAndIndicators();
                    ImageView clickedView = pieceViews.get(targetLoc);
                    if (clickedView != null) {
                        handlePieceClick(clickedPiece, clickedView);
                    }
                } else {
                    clearSelectionAndIndicators();
                }
            }
        });
    }

    private void executeMove(MoveOnBoard move) {
        this.currentMove = move;
        clearSelectionAndIndicators();

        if (isNetworkMode) {
            gameClient.sendMoveRequest(move);
        } else {
            MoveOnBoardNotated result = session.move(move);
            if (result != null) {
                handleMoveResult(result);
            }
        }
    }

    private void handleMoveResult(MoveOnBoardNotated result) {
        playMoveSound();
        checkSpecialVerdict(result);
        refreshBoardFromModel();
        refreshHistoryFromModel();
        checkGameEnd();
    }

    private void checkSpecialVerdict(MoveOnBoardNotated move) {
        Verdict verdict = move.verdict;

        switch (verdict) {
            case CHECK -> showInfo("将军！");
            case CHECKMATE -> {
                Side winner = session.getCurrentSide();
                showGameOver("将死！", winner);
            }
            case STALEMATE -> showGameOver("困毙！", session.getCurrentSide());
            case SUICIDE -> showWarning("自杀走法无效");
            default -> {}
        }
    }

    private void showCheckAnimation(Side sideInCheck) {
        ArrayList<Location> kingLocations = session.getBoard().findLocation(General.$, sideInCheck);
        if (!kingLocations.isEmpty()) {
            Location kingLoc = kingLocations.get(0);
            ImageView kingView = pieceViews.get(kingLoc);
            if (kingView != null) {
                Timeline flash = new Timeline(
                    new KeyFrame(Duration.ZERO, new KeyValue(kingView.opacityProperty(), 1.0)),
                    new KeyFrame(Duration.millis(200), new KeyValue(kingView.opacityProperty(), 0.3)),
                    new KeyFrame(Duration.millis(400), new KeyValue(kingView.opacityProperty(), 1.0))
                );
                flash.setCycleCount(3);
                flash.play();
            }
        }
    }

    private void checkGameEnd() {
        if (session == null) return;
        
        Board board = session.getBoard();
        Side currentSide = session.getCurrentSide();
        
        // 检查当前方是否有合法走法
        ArrayList<PieceOnBoard> pieces = board.getOnBoardPieces(currentSide);
        boolean hasLegalMove = false;
        
        for (PieceOnBoard pob : pieces) {
            if (!pob.legalMoves().isEmpty()) {
                hasLegalMove = true;
                break;
            }
        }
        
        if (!hasLegalMove) {
            // 当前方无法走棋 - 困毙
            Side winner = currentSide.opposite();
            showGameOver("困毙！", winner);
            disableAllButtons();
        }
    }

    // ==================== 工具按钮处理 ====================

    private void handleUndoRequest() {
        if (!isCurrentPlayerTurn()) {
            showWarning("不是你的回合，无法悔棋");
            return;
        }

        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), "确认悔棋", "确定要悔棋吗？");
        if (confirm) {
            if (isNetworkMode) {
                gameClient.sendUndoRequest();
            } else {
                boolean success = session.undo(localPlayerID);
                if (success) {
                    refreshBoardFromModel();
                    refreshHistoryFromModel();
                } else {
                    showWarning("无法悔棋");
                }
            }
        }
    }

    private void handleDrawRequest() {
        if (!isCurrentPlayerTurn()) {
            showWarning("不是你的回合，无法求和");
            return;
        }

        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), "请求和棋", "向对手发送和棋请求？");
        if (confirm) {
            if (isNetworkMode) {
                gameClient.sendDrawRequest();
            } else {
                showInfo("和棋请求已发送");
            }
        }
    }

    private void handleResignRequest() {
        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), "确认认输", "确定要认输吗？");
        if (confirm) {
            if (isNetworkMode) {
                gameClient.sendResignRequest();
            } else {
                if (session != null && session.isPlayerInSession(localPlayerID)) {
                    session.resign(localPlayerID);
                }
                showGameOver("你已认输", session.getCurrentSide().opposite());
                disableAllButtons();
            }
        }
    }

    // ==================== UI 辅助方法 ====================

    private void clearSelectionAndIndicators() {
        for (ImageView view : pieceViews.values()) {
            view.getStyleClass().remove("selected");
        }
        boardPane.getChildren().removeIf(node ->
                node.getStyleClass().contains("legal-move-indicator"));
        boardPane.setOnMouseClicked(null);
    }

    // ==================== 历史按钮相关 ====================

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
        Board tempBoard = new Board(fen);
        displayBoardSnapshot(tempBoard);
    }

    private void displayBoardSnapshot(Board board) {
        Platform.runLater(() -> {
            boardPane.getChildren().removeIf(node -> 
                node instanceof ImageView && node != boardBackground);
            pieceViews.clear();
            
            for (Side side : Side.values()) {
                ArrayList<PieceOnBoard> pieces = board.getOnBoardPieces(side);
                for (PieceOnBoard pob : pieces) {
                    if (pob != null && pob.isAlive()) {
                        ImageView view = createPieceViewReadOnly(pob);
                        double offsetX = (CELL_WIDTH - view.getFitWidth()) / 2;
                        double offsetY = (CELL_HEIGHT - view.getFitHeight()) / 2;
                        view.setLayoutX(pob.getLocation().getX() * CELL_WIDTH + offsetX);
                        view.setLayoutY(pob.getLocation().getY() * CELL_HEIGHT + offsetY);
                        boardPane.getChildren().add(view);
                        pieceViews.put(pob.getLocation(), view);
                    }
                }
            }
        });
    }

    private ImageView createPieceViewReadOnly(PieceOnBoard pob) {
        ResID resId = getResId(pob);
        Image image = ResourcesManager.getInstance().getImage(resId);
        
        ImageView view = new ImageView(image);
        view.setFitWidth(CELL_WIDTH * 0.8);
        view.setFitHeight(CELL_HEIGHT * 0.8);
        view.getStyleClass().add("chess-piece");
        view.setOpacity(0.95);
        return view;
    }

    private void returnToLatestPosition() {
        if (session == null) return;
        
        int latestStep = session.getMovesHistory().size() - 1;
        if (currentViewingStep != latestStep) {
            currentViewingStep = latestStep;
            refreshBoardFromModel();
            if (latestStep >= 0) {
                updateMoveButtonSelection(latestStep);
            }
        }
    }

    // ==================== 回放模式 ====================

    private void initReplayMode() {
        this.isReplayMode = true;
        this.isNetworkMode = false;
        this.currentReplayActions = replayActions;
        this.replayIndex = 0;
        
        if (historyTitle != null) {
            historyTitle.setText("回放模式");
            historyTitle.getStyleClass().add("replay-mode");
        }
        
        if (replayNavButtons != null) {
            replayNavButtons.setVisible(true);
            replayNavButtons.setManaged(true);
        }
        
        if (toolButtonsContainer != null) {
            toolButtonsContainer.setVisible(false);
            toolButtonsContainer.setManaged(false);
        }
        
        if (btnBackToLobby != null) {
            btnBackToLobby.setVisible(true);
            btnBackToLobby.setManaged(true);
        }
        
        buildReplayHistoryButtons();
        updateReplayNavState();
        
        // 初始化棋盘
        String fenCode = replaySession != null ? replaySession.fenCode() : null;
        if (fenCode == null || fenCode.isEmpty()) {
            fenCode = Board.INITIAL_CODE.toString();
        }
        Board initialBoard = new Board(new FENCode(fenCode));
        displayBoardSnapshot(initialBoard);
    }

    private void buildReplayHistoryButtons() {
        if (historyRows == null || currentReplayActions == null) return;
        
        historyRows.getChildren().clear();
        moveButtonList.clear();
        
        List<HttpsClient.ActionRecord.Move> moves = currentReplayActions.stream()
            .filter(a -> a instanceof HttpsClient.ActionRecord.Move)
            .map(a -> (HttpsClient.ActionRecord.Move) a)
            .toList();
        
        for (int round = 0; round < (moves.size() + 1) / 2; round++) {
            HBox row = createReplayHistoryRow(moves, round);
            historyRows.getChildren().add(row);
        }
        
        currentViewingStep = 0;
        updateReplayNavState();
    }

    private HBox createReplayHistoryRow(List<HttpsClient.ActionRecord.Move> moves, int round) {
        HBox row = new HBox(5);
        row.getStyleClass().add("history-row");
        
        Label roundLabel = new Label((round + 1) + ".");
        roundLabel.getStyleClass().add("round-number");
        roundLabel.setMinWidth(30);
        row.getChildren().add(roundLabel);
        
        int redIndex = round * 2;
        if (redIndex < moves.size()) {
            Button redBtn = createReplayMoveButton(moves.get(redIndex), redIndex, true);
            row.getChildren().add(redBtn);
            moveButtonList.add(redBtn);
        }
        
        int blackIndex = round * 2 + 1;
        if (blackIndex < moves.size()) {
            Button blackBtn = createReplayMoveButton(moves.get(blackIndex), blackIndex, false);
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

    private Button createReplayMoveButton(HttpsClient.ActionRecord.Move move, int stepIndex, boolean isRed) {
        String notation = move.notationChn() != null 
            ? move.notationChn() 
            : String.format("(%d,%d)→(%d,%d)", move.fromX(), move.fromY(), move.toX(), move.toY());
        
        Button btn = new Button(notation);
        btn.getStyleClass().add("move-button");
        btn.getStyleClass().add(isRed ? "red" : "black");
        btn.setUserData(stepIndex);
        
        btn.setOnAction(e -> {
            replayIndex = stepIndex + 1;
            jumpToReplayStep(replayIndex);
            updateMoveButtonSelection(stepIndex);
        });
        
        return btn;
    }

    @FXML
    private void onReplayFirst() {
        replayIndex = 0;
        jumpToReplayStep(0);
        updateReplayNavState();
    }

    @FXML
    private void onReplayPrev() {
        if (replayIndex > 0) {
            replayIndex--;
            jumpToReplayStep(replayIndex);
            updateReplayNavState();
        }
    }

    @FXML
    private void onReplayNext() {
        int maxSteps = countMoveActions();
        if (replayIndex < maxSteps) {
            replayIndex++;
            jumpToReplayStep(replayIndex);
            updateReplayNavState();
        }
    }

    @FXML
    private void onReplayLast() {
        replayIndex = countMoveActions();
        jumpToReplayStep(replayIndex);
        updateReplayNavState();
    }

    @FXML
    private void onBackToLobby() {
        Main.switchTo(Main.AppScene.GAME_LOBBY);
    }

    private void updateReplayNavState() {
        if (!isReplayMode) return;
        
        int maxSteps = countMoveActions();
        
        if (replayProgress != null) {
            replayProgress.setText(replayIndex + " / " + maxSteps);
        }
        
        if (btnFirst != null) btnFirst.setDisable(replayIndex == 0);
        if (btnPrev != null) btnPrev.setDisable(replayIndex == 0);
        if (btnNext != null) btnNext.setDisable(replayIndex >= maxSteps);
        if (btnLast != null) btnLast.setDisable(replayIndex >= maxSteps);
        
        if (replayIndex > 0) {
            updateMoveButtonSelection(replayIndex - 1);
        }
    }

    private int countMoveActions() {
        if (currentReplayActions == null) return 0;
        return (int) currentReplayActions.stream()
            .filter(a -> a instanceof HttpsClient.ActionRecord.Move)
            .count();
    }

    private void jumpToReplayStep(int step) {
        if (!isReplayMode || currentReplayActions == null) return;
        
        String fenCode = replaySession != null ? replaySession.fenCode() : null;
        if (fenCode == null || fenCode.isEmpty()) {
            fenCode = Board.INITIAL_CODE.toString();
        }
        Board tempBoard = new Board(new FENCode(fenCode));
        
        int moveCount = 0;
        for (HttpsClient.ActionRecord action : currentReplayActions) {
            if (action instanceof HttpsClient.ActionRecord.Move move) {
                if (moveCount >= step) break;
                
                Location from = new Location(move.fromX(), move.fromY());
                Location to = new Location(move.toX(), move.toY());
                PieceOnBoard pob = tempBoard.at(from);
                if (pob != null) {
                    tempBoard.move(new MoveOnBoard(pob, to));
                }
                moveCount++;
            }
        }
        
        displayBoardSnapshot(tempBoard);
    }

    // ==================== 游戏结束处理 ====================

    private void showGameOver(String message, Side winner) {
        Platform.runLater(() -> {
            String winnerText = winner == Side.RED ? "红方获胜" : "黑方获胜";
            ModernDialog.showInfoLarge(Main.getPrimaryStage(), "游戏结束", 
                message + "\n\n" + winnerText);
            disableAllButtons();
        });
    }

    private void handleGameEnd() {
        disableAllButtons();
        Main.switchTo(Main.AppScene.GAME_LOBBY);
    }

    private void disableAllButtons() {
        if (undoButton != null) undoButton.setDisable(true);
        if (drawButton != null) drawButton.setDisable(true);
        if (resignButton != null) resignButton.setDisable(true);
    }

    // ==================== 网络层接口 ====================

    public interface GameClient {
        void sendMoveRequest(MoveOnBoard move);
        void sendUndoRequest();
        void sendDrawRequest();
        void sendResignRequest();
        void addStateListener(Consumer<Session> listener);
    }

    private class LocalGameClient implements GameClient {
        private final List<Consumer<Session>> listeners = new ArrayList<>();

        @Override
        public void sendMoveRequest(MoveOnBoard move) {
            MoveOnBoardNotated result = session.move(move);
            if (result != null) {
                handleMoveResult(result);
                notifyListeners();
            }
        }

        @Override
        public void sendUndoRequest() {
            boolean success = session.undo(localPlayerID);
            if (success) {
                refreshBoardFromModel();
                refreshHistoryFromModel();
                notifyListeners();
            }
        }

        @Override
        public void sendDrawRequest() {
            showInfo("本地模式不支持和棋请求");
        }

        @Override
        public void sendResignRequest() {
            if (session.isPlayerInSession(localPlayerID)) {
                session.resign(localPlayerID);
            }
            showGameOver("你已认输", session.getCurrentSide().opposite());
        }

        @Override
        public void addStateListener(Consumer<Session> listener) {
            listeners.add(listener);
        }

        private void notifyListeners() {
            for (Consumer<Session> listener : listeners) {
                listener.accept(session);
            }
        }
    }

    private class NetworkGameClient implements GameClient {
        private final List<Consumer<Session>> listeners = new ArrayList<>();

        @Override
        public void sendMoveRequest(MoveOnBoard move) {
            if (tcpClient != null) {
                tcpClient.move(currentSessionId, 
                    move.from.getX(), move.from.getY(), 
                    move.to.getX(), move.to.getY());
            }
        }

        @Override
        public void sendUndoRequest() {
            if (tcpClient != null) {
                tcpClient.undo(currentSessionId);
            }
        }

        @Override
        public void sendDrawRequest() {
            if (tcpClient != null) {
                tcpClient.requestDraw(currentSessionId);
            }
        }

        @Override
        public void sendResignRequest() {
            if (tcpClient != null) {
                tcpClient.resign(currentSessionId);
            }
        }

        @Override
        public void addStateListener(Consumer<Session> listener) {
            listeners.add(listener);
        }
    }

    // ==================== 辅助方法 ====================

    private boolean isCurrentPlayerTurn() {
        if (session == null || localPlayerID == null) return false;
        return session.getCurrentPlayerID().equals(localPlayerID);
    }

    private void showInfo(String message) {
        Platform.runLater(() -> {
            ModernDialog.showInfo(Main.getPrimaryStage(), "提示", message);
        });
    }

    private void showWarning(String message) {
        Platform.runLater(() -> {
            ModernDialog.showInfo(Main.getPrimaryStage(), "警告", message);
        });
    }

    private void showError(String message) {
        Platform.runLater(() -> {
            ModernDialog.showError(Main.getPrimaryStage(), "错误", message);
        });
    }

    private void playMoveSound() {
        // 使用 ResourcesManager 获取音效（如果已加载）
        try {
            Media sound = ResourcesManager.getInstance().getMedia(ResID.MOVE_SOUND);
            if (sound != null) {
                javafx.scene.media.MediaPlayer player = new javafx.scene.media.MediaPlayer(sound);
                player.play();
            }
        } catch (Exception e) {
            // 音效未配置，静默处理
        }
    }

    private void playInvalidMoveSound() {
        try {
            Media sound = ResourcesManager.getInstance().getMedia(ResID.INVALID_SOUND);
            if (sound != null) {
                javafx.scene.media.MediaPlayer player = new javafx.scene.media.MediaPlayer(sound);
                player.play();
            }
        } catch (Exception e) {
            // 音效未配置，静默处理
        }
    }

    /**
     * 游戏结束时调用（由 ClientEventListener 调用）
     */
    public void onGameEnded() {
        Platform.runLater(() -> {
            disableAllButtons();
            // 禁用棋子点击
            for (ImageView view : pieceViews.values()) {
                view.setOnMouseClicked(null);
            }
        });
    }

    /**
     * 初始化本地演示模式（用于测试）
     */
    private void initLocalDemoMode() {
        // 创建本地 Session，使用初始棋盘布局
        this.session = new Session(null, null, Board.INITIAL_CODE, false, 0, 0);
        this.isNetworkMode = false;
        this.gameClient = new LocalGameClient();
        
        // 刷新棋盘显示
        refreshBoardFromModel();
        refreshHistoryFromModel();
        
        System.out.println("✅ 本地演示模式已启动");
    }
}