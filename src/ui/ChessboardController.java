package ui;

import core.*;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.stage.Stage;
import javafx.util.Duration;
import session.Session;
import session.SessionManager;
import javafx.geometry.Pos; // 👈 必须导入
import javafx.scene.text.Text; // 👈 必须导入
import javafx.scene.text.Font; // 👈 必须导入
import javafx.scene.effect.DropShadow; // 👈 替代 CSS dropshadow
import javafx.scene.paint.Color; // 👈 用于 DropShadow


import java.net.URL;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class ChessboardController implements Initializable {

    // FXML 绑定
    @FXML private AnchorPane boardPane;
    @FXML private ImageView boardBackground;
    @FXML private VBox historyButtons;
    @FXML private ScrollPane historyScrollPane;
    @FXML private Button undoButton;
    @FXML private Button drawButton;
    @FXML private Button resignButton;

    // 游戏状态
    private Session session;
    private boolean isAnimating = false;
    private final Map<Location, ImageView> pieceViews = new ConcurrentHashMap<>();
    private final List<Button> historyButtonList = new ArrayList<>();

    private UUID localPlayerID; // 本地玩家ID
    private boolean isNetworkMode = false; // 是否联机模式// 动画状态
    private MoveOnBoard currentMove = null; // 正在处理的移动

    // 棋盘尺寸
    private static final int BOARD_WIDTH = 600;
    private static final int BOARD_HEIGHT = 700;
    private static final int CELL_WIDTH = BOARD_WIDTH / 9;
    private static final int CELL_HEIGHT = BOARD_HEIGHT / 10;

    // 网络层接口（抽象，便于替换）这个我不知道咋搞
    private GameClient gameClient;

    //初始化
    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupBoardBackground();
        setupEventHandlers();
        setupNetworkLayer();
    }


    private void setupNetworkLayer() {
        this.gameClient = new LocalGameClient(); // 默认使用本地模式
    }
   //设置网络客户端（联机时调用）

    public void setGameClient(GameClient client) {
        this.gameClient = client;
        this.isNetworkMode = true;
    }

    // 设置会话（支持本地/网络模式）

    public void setSession(Session session, UUID localPlayerID) {
        this.session = session;
        this.localPlayerID = localPlayerID;

        // 初始化棋盘
        refreshBoardFromModel();

        // 初始化历史
        refreshHistoryFromModel();

        // 注册状态监听器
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

    // ==================== 核心功能 ====================

    // 刷新棋盘视图（安全线程）

    public void refreshBoardFromModel() {
        if (session == null || isAnimating) return;

        Platform.runLater(() -> {
            // 清除现有视图
            pieceViews.clear();
            boardPane.getChildren().clear();
            boardPane.getChildren().add(boardBackground);

            // 重绘所有存活棋子
            Board board = session.getBoard();
            Side currentSide = session.getCurrentSide();

            for (int x = 0; x < Board.WIDTH; x++) {
                for (int y = 0; y < Board.HEIGHT; y++) {
                    PieceOnBoard pob = board.at(x, y);
                    if (pob != null && pob.isAlive()) {
                        // 创建棋子视图
                        ImageView pieceView = createPieceView(pob, currentSide);
                        pieceView.setTranslateX(x * CELL_WIDTH);
                        pieceView.setTranslateY(y * CELL_HEIGHT);
                        pieceViews.put(new Location(x, y), pieceView);
                        boardPane.getChildren().add(pieceView);

                        // 检查将军状态
                        if (isKingInCheck(pob)) {
                            highlightKingInCheck(pob);
                        }
                    }
                }
            }
        });
    }

   // 检查是否为将/帅且处于被将军状态

    private boolean isKingInCheck(PieceOnBoard pob) {
        if (!(pob.getPieceT() == General.$)) return false;

        // 获取当前棋盘状态
        Board board = session.getBoard();
        Side side = pob.getSide();

        // 检查是否有对方棋子可攻击将/帅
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

    // 高亮显示被将军的将/帅 - 临时移除（依赖未定义字段）

    private void highlightKingInCheck(PieceOnBoard king) {
        // 临时注释：这个方法依赖 kingView 等未定义字段
        // 后续修复时添加
    }

  //创建棋子视图（带选中状态）

    private ImageView createPieceView(PieceOnBoard pob, Side currentSide) {
        ResID resId = getResId(pob);
        Image image = ResourcesManager.getInstance().get_image(resId);

        ImageView view = new ImageView(image);
        view.setFitWidth(CELL_WIDTH * 0.8);
        view.setFitHeight(CELL_HEIGHT * 0.8);
        view.getStyleClass().add("chess-piece");

        // 设置点击事件
        view.setOnMouseClicked(e -> {
            if (isAnimating || (isNetworkMode && !isCurrentPlayerTurn())) return;
            handlePieceClick(pob, view);
        });

        // 高亮当前回合方的棋子
        if (pob.getSide() == currentSide && !isNetworkMode) {
            // 临时注释：DropShadow 未导入
            // view.setEffect(new DropShadow(10, Color.YELLOW));
        }

        return view;
    }

    //安全获取棋子资源ID

    private ResID getResId(PieceOnBoard pob) {
        if (pob == null) return ResID.rG;

        // 通过类名判断（避免访问 protected 字段）
        String className = pob.getClass().getSimpleName();
        Side side = pob.getSide(); // 使用公共方法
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

    // 棋子点击事件

    private void handlePieceClick(PieceOnBoard pob, ImageView view) {
        // 检查是否为当前玩家回合
        if (!isCurrentPlayerTurn()) {
            showInfo("等待对手操作");
            return;
        }

        // 检查是否为当前回合方的棋子
        Side currentSide = session.getCurrentSide();
        if (pob.getSide() != currentSide) {
            showWarning("这不是你的棋子");
            return;
        }

        // 清除之前的选择
        clearSelectionAndIndicators();

        // 选中当前棋子
        view.getStyleClass().add("selected");

        // 显示合法移动位置
        showLegalMoves(pob);

        // 设置目标位置监听器
        setupTargetClickHandler(pob);
    }

    // 显示合法移动位置

    private void showLegalMoves(PieceOnBoard pob) {
        ArrayList<MoveOnBoard> legalMoves = pob.legalMoves();

        for (MoveOnBoard move : legalMoves) {
            Location target = move.to;

            // 创建高亮指示器
            Circle indicator = new Circle(8, Color.RED);
            indicator.getStyleClass().add("legal-move-indicator");
            indicator.setTranslateX(target.getX() * CELL_WIDTH + CELL_WIDTH / 2);
            indicator.setTranslateY(target.getY() * CELL_HEIGHT + CELL_HEIGHT / 2);

            // 检查是否为吃子位置
            PieceOnBoard targetPiece = session.getBoard().at(target.getX(), target.getY());
            if (targetPiece != null && targetPiece.isAlive() &&
                    targetPiece.getSide() != pob.getSide()) {
                indicator.setFill(Color.ORANGERED); // 吃子位置用橙红色
            }

            boardPane.getChildren().add(indicator);
        }
    }

    // 设置目标位置点击处理器

    private void setupTargetClickHandler(PieceOnBoard fromPiece) {
        boardPane.setOnMouseClicked(e -> {
            double x = e.getX();
            double y = e.getY();
            int col = (int) (x / CELL_WIDTH);
            int row = (int) (y / CELL_HEIGHT);

            // 边界检查
            if (col < 0 || col >= Board.WIDTH || row < 0 || row >= Board.HEIGHT) {
                clearSelectionAndIndicators();
                return;
            }

            Location target = new Location(col, row);
            MoveOnBoard selectedMove = null;

            // 检查是否为合法移动
            for (MoveOnBoard move : fromPiece.legalMoves()) {
                if (move.to.equals(target)) {
                    selectedMove = move;
                    break;
                }
            }

            if (selectedMove != null) {
                executeMove(selectedMove);
            } else {
                playInvalidMoveSound();
                showInfo("非法移动位置");
            }

            clearSelectionAndIndicators();
        });
    }

  // 执行移动（本地或网络）

    private void executeMove(MoveOnBoard move) {
        this.currentMove = move;

        if (isNetworkMode) {
            // 联机模式：发送到服务器
            gameClient.sendMoveRequest(move);
        } else {
            // 本地模式：直接执行
            Platform.runLater(() -> {
                try {
                    MoveOnBoardNotated result = session.move(move);
                    handleMoveResult(result);
                } catch (Exception ex) {
                    showError("移动失败: " + ex.getMessage());
                }
            });
        }
    }

   // 处理移动结果

    private void handleMoveResult(MoveOnBoardNotated result) {
        // 播放移动音效
        playMoveSound();

        // 检查特殊状态
        checkSpecialVerdict(result);

        // 刷新UI
        refreshBoardFromModel();
        refreshHistoryFromModel();

        // 检查游戏是否结束
        checkGameEnd();
    }

    //检查特殊游戏状态（将军、将死等）

    private void checkSpecialVerdict(MoveOnBoardNotated move) {
        Verdict verdict = move.getVerdict(); // 使用 getter 方法

        switch (verdict) {
            case CHECK:
                showCheckAnimation(move.piece.getSide().opposite());
                showInfo("将军！");
                break;
            case CHECKMATE:
                showGameOver("将死", move.piece.getSide());
                break;
            case STALEMATE:
                showGameOver("和棋（无合法走法）", null);
                break;
            case SUICIDE:
                showWarning("自杀移动");
                break;
        }
    }

  // 显示将军动画

    private void showCheckAnimation(Side sideInCheck) {
        // 闪烁被将军方的将/帅
        ArrayList<Location> kingLocations = session.getBoard().findLocation(General.$, sideInCheck);
        if (!kingLocations.isEmpty()) {
            Location kingLoc = kingLocations.get(0);
            ImageView kingView = pieceViews.get(kingLoc);
            if (kingView != null) {
                Timeline timeline = new Timeline(
                        new KeyFrame(Duration.ZERO, new KeyValue(kingView.scaleXProperty(), 1.2)),
                        new KeyFrame(Duration.ZERO, new KeyValue(kingView.scaleYProperty(), 1.2)),
                        new KeyFrame(Duration.seconds(0.1), new KeyValue(kingView.scaleXProperty(), 1.0)),
                        new KeyFrame(Duration.seconds(0.1), new KeyValue(kingView.scaleYProperty(), 1.0))
                );
                timeline.setCycleCount(3);
                timeline.play();
            }
        }
    }
//检查游戏是否结束

    private void checkGameEnd() {
        // 检查是否有玩家认输
        if (session.isGameOver()) {
            showGameOver(session.getGameResult().toString(), session.getCurrentSide().opposite());
            disableAllButtons();
        }
    }

    // ==================== 工具按钮处理 ====================

    private void handleUndoRequest() {
        if (!isCurrentPlayerTurn()) {
            showWarning("不是你的回合，无法悔棋");
            return;
        }

        ConfirmationDialog.show("确认悔棋", "确定要悔棋吗？", () -> {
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
        });
    }

    private void handleDrawRequest() {
        if (!isCurrentPlayerTurn()) {
            showWarning("不是你的回合，无法求和");
            return;
        }

        ConfirmationDialog.show("请求和棋", "向对手发送和棋请求？", () -> {
            if (isNetworkMode) {
                gameClient.sendDrawRequest();
            } else {
                showInfo("和棋请求已发送");
            }
        });
    }

    private void handleResignRequest() {
        ConfirmationDialog.show("确认认输", "确定要认输吗？", () -> {
            if (isNetworkMode) {
                gameClient.sendResignRequest();
            } else {
                if (SessionManager.isPlayerInSession(session, localPlayerID)) {
                    session.resign(localPlayerID);
                }
                showGameOver("你已认输", session.getCurrentSide().opposite());
                disableAllButtons();
            }
        });
    }

    // ==================== UI 辅助方法 ====================

    private void clearSelectionAndIndicators() {
        // 清除棋子选中状态
        for (ImageView view : pieceViews.values()) {
            view.getStyleClass().remove("selected");
        }

        // 清除合法移动指示器
        boardPane.getChildren().removeIf(node ->
                node.getStyleClass().contains("legal-move-indicator"));

        // 清除目标位置监听器
        boardPane.setOnMouseClicked(null);
    }

    private void refreshHistoryFromModel() {
        Platform.runLater(() -> {
            historyButtonList.clear();
            historyButtons.getChildren().clear();

            if (session == null) return;

            List<MoveOnBoardNotated> movesHistory = session.getMovesHistory();
            for (int i = 0; i < movesHistory.size(); i++) {
                MoveOnBoardNotated move = movesHistory.get(i);
                Button button = createHistoryButton(move, i);
                historyButtonList.add(button);
                historyButtons.getChildren().add(button);
            }

            // 滚动到最新步
            if (!historyButtonList.isEmpty()) {
                Platform.runLater(() -> historyScrollPane.setVvalue(1.0));
            }
        });
    }

    private Button createHistoryButton(MoveOnBoardNotated move, int index) {
        Button button = new Button(move.notationChn);
        button.getStyleClass().addAll("history-button",
                (index % 2 == 0) ? "red" : "black");
        // 临时注释：跳转功能留到后续修复
        // button.setOnAction(e -> jumpToHistoryStep(index));
        return button;
    }

    // ==================== 游戏结束处理 ====================

    private void showGameOver(String message, Side winner) {
        // 创建游戏结束面板
        AnchorPane gameOverPane = new AnchorPane();
        gameOverPane.setStyle("-fx-background-color: rgba(0, 0, 0, 0.7); -fx-padding: 20;");
        gameOverPane.setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);

        VBox content = new VBox(20);
        content.setAlignment(Pos.CENTER);

        Text title = new Text("游戏结束");
        title.setFont(Font.font("Microsoft YaHei", 32));
        title.setStyle("-fx-fill: white; -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.5), 4, 0, 0, 1);");

        Text result = new Text(message);
        result.setFont(Font.font("Microsoft YaHei", 24));
        result.setStyle("-fx-fill: #FFD700; -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.5), 4, 0, 0, 1);");

        Button returnButton = new Button("返回大厅");
        returnButton.setStyle("-fx-font-size: 16; -fx-background-color: #4CAF50; -fx-text-fill: white;");
        returnButton.setOnAction(e -> handleGameEnd());

        content.getChildren().addAll(title, result, returnButton);
        AnchorPane.setTopAnchor(content, 200.0);
        AnchorPane.setLeftAnchor(content, 150.0);

        gameOverPane.getChildren().add(content);
        boardPane.getChildren().add(gameOverPane);
    }

    private void handleGameEnd() {
        Stage stage = (Stage) boardPane.getScene().getWindow();
        stage.close();
        // 返回大厅逻辑
    }

    private void disableAllButtons() {
        undoButton.setDisable(true);
        drawButton.setDisable(true);
        resignButton.setDisable(true);
    }

    // ==================== 网络层接口 ====================

   //网络客户端接口

    public interface GameClient {
        void sendMoveRequest(MoveOnBoard move);
        void sendUndoRequest();
        void sendDrawRequest();
        void sendResignRequest();

        void addStateListener(Consumer<Session> listener);
    }

   // 本地模式客户端（单机）

    private class LocalGameClient implements GameClient {
        @Override
        public void sendMoveRequest(MoveOnBoard move) {
            Platform.runLater(() -> {
                try {
                    MoveOnBoardNotated result = session.move(move);
                    handleMoveResult(result);
                } catch (Exception ex) {
                    showError("移动失败: " + ex.getMessage());
                }
            });
        }

        @Override
        public void sendUndoRequest() {
            boolean success = session.undo(localPlayerID);
            if (success) {
                refreshBoardFromModel();
                refreshHistoryFromModel();
            } else {
                showWarning("无法悔棋");
            }
        }

        @Override
        public void sendDrawRequest() {
            showInfo("和棋请求已发送");
        }

        @Override
        public void sendResignRequest() {
            if (SessionManager.isPlayerInSession(session, localPlayerID)) {
                session.resign(localPlayerID);
            }
            showGameOver("你已认输", session.getCurrentSide().opposite());
            disableAllButtons();
        }

        @Override
        public void addStateListener(Consumer<Session> listener) {
            // 本地模式不需要
        }
    }
// 网络客户端（联机）

    private class NetworkGameClient implements GameClient {
        private final List<Consumer<Session>> stateListeners = new ArrayList<>();

        @Override
        public void sendMoveRequest(MoveOnBoard move) {
            // 发送到服务器
            // 服务器响应后触发 stateListeners
        }

        @Override
        public void sendUndoRequest() {
            // 发送到服务器
        }

        @Override
        public void sendDrawRequest() {
            // 发送到服务器
        }

        @Override
        public void sendResignRequest() {
            // 发送到服务器
        }

        @Override
        public void addStateListener(Consumer<Session> listener) {
            stateListeners.add(listener);
        }

        // 服务器消息处理
        private void handleServerUpdate(Session newState) {
            stateListeners.forEach(listener -> listener.accept(newState));
        }
    }

    // ==================== 辅助方法 ====================

    private boolean isCurrentPlayerTurn() {
        return session.getCurrentPlayerID().equals(localPlayerID);
    }

    private void showInfo(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("提示");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showWarning(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING);
        alert.setTitle("警告");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void showError(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("错误");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    private void playMoveSound() {
        // TODO: 播放移动音效
    }

    private void playInvalidMoveSound() {
        // TODO: 播放非法移动音效
    }

    private void setupBoardBackground() {
        // 修复资源路径
        boardBackground.setImage(new Image("/ui/resources/img/board_new.png"));
        boardBackground.setFitWidth(BOARD_WIDTH);
        boardBackground.setFitHeight(BOARD_HEIGHT);
        boardPane.setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);
    }

    private void setupEventHandlers() {
        undoButton.setOnAction(e -> handleUndoRequest());
        drawButton.setOnAction(e -> handleDrawRequest());
        resignButton.setOnAction(e -> handleResignRequest());
    }

    // 工具类
    static class ConfirmationDialog {
        public static void show(String title, String content, Runnable onConfirm) {
            Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
            alert.setTitle(title);
            alert.setHeaderText(null);
            alert.setContentText(content);

            Optional<ButtonType> result = alert.showAndWait();
            if (result.isPresent() && result.get() == ButtonType.OK) {
                onConfirm.run();
            }
        }
    }
}


/*登录，注册（弹窗）  ，游客登陆，音乐，展示对局列表，时间对象，返回session，输入用户名邀请加入，可以选择时间（直接判），提和，悔棋，认输，历史记录，（状态栏）两边用户名字，
已经吃掉的子，计时器，结算界面*/