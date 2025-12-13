package ui.components;

import core.*;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.AnchorPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;
import ui.ResID;
import ui.ResourcesManager;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * 棋盘面板组件 - 封装棋盘渲染和用户交互
 * 
 * <p>职责：
 * <ol>
 *   <li>棋盘背景和棋子渲染</li>
 *   <li>棋子选中、合法走步提示</li>
 *   <li>走棋动画、将军动画</li>
 *   <li>对外暴露走棋回调（不直接处理网络通信）</li>
 * </ol>
 * 
 * <p>使用示例：
 * <pre>{@code
 * GamePane gamePane = new GamePane();
 * gamePane.setBoard(board);
 * gamePane.setInteractive(true, Side.RED);
 * gamePane.setOnMoveRequest(move -> tcpClient.sendMove(move));
 * }</pre>
 */
public class GamePane extends AnchorPane {
    
    // ==================== 尺寸常量 ====================
    
    public static final int BOARD_WIDTH = 600;
    public static final int BOARD_HEIGHT = 700;
    public static final int CELL_WIDTH = BOARD_WIDTH / 9;
    public static final int CELL_HEIGHT = BOARD_HEIGHT / 10;
    
    // ==================== 内部状态 ====================
    
    private Board board;
    private final Map<Location, ImageView> pieceViews = new ConcurrentHashMap<>();
    private final ImageView boardBackground = new ImageView();
    private PieceOnBoard selectedPiece;
    private boolean isAnimating = false;
    
    // ==================== 交互控制 ====================
    
    /** 是否允许用户交互（选棋、走棋） */
    private final BooleanProperty interactive = new SimpleBooleanProperty(false);
    
    /** 当前允许操作的一方（仅在 interactive=true 时生效） */
    private final ObjectProperty<Side> playableSide = new SimpleObjectProperty<>(null);
    
    // ==================== 事件回调 ====================
    
    /** 用户请求走棋时的回调（由外部处理网络通信） */
    private Consumer<MoveOnBoard> onMoveRequest;
    
    /** 棋子被选中时的回调 */
    private Consumer<PieceOnBoard> onPieceSelected;
    
    /** 走棋完成后的回调（动画结束后） */
    private Consumer<MoveOnBoard> onMoveAnimationComplete;
    
    // ==================== 构造函数 ====================
    
    public GamePane() {
        initialize();
    }
    
    public GamePane(Board board) {
        this();
        setBoard(board);
    }
    
    private void initialize() {
        // 设置面板尺寸
        setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);
        setMinSize(BOARD_WIDTH, BOARD_HEIGHT);
        setMaxSize(BOARD_WIDTH, BOARD_HEIGHT);
        
        // 设置背景图片
        setupBoardBackground();
        
        // 添加样式类
        getStyleClass().add("game-pane");
    }
    
    private void setupBoardBackground() {
        try {
            Image boardImage = new Image("/img/board_new.png");
            boardBackground.setImage(boardImage);
            boardBackground.setFitWidth(BOARD_WIDTH);
            boardBackground.setFitHeight(BOARD_HEIGHT);
            boardBackground.setPreserveRatio(false);
            getChildren().add(boardBackground);
        } catch (Exception e) {
            System.err.println("⚠️ 无法加载棋盘背景图片: " + e.getMessage());
        }
    }
    
    // ==================== 核心 API ====================
    
    /**
     * 设置棋盘状态并刷新显示
     * @param board 棋盘对象
     */
    public void setBoard(Board board) {
        this.board = board;
        clearSelection();
        refreshDisplay();
    }
    
    /**
     * 从 FEN 码设置棋盘
     * @param fen FEN 码对象
     */
    public void setBoard(FENCode fen) {
        setBoard(new Board(fen));
    }
    
    /**
     * 从 FEN 字符串设置棋盘
     * @param fenString FEN 字符串
     */
    public void setBoard(String fenString) {
        setBoard(new FENCode(fenString));
    }
    
    /**
     * 获取当前棋盘对象
     */
    public Board getBoard() {
        return board;
    }
    
    /**
     * 应用走棋（带动画）
     * @param move 走棋对象
     */
    public void applyMove(MoveOnBoard move) {
        applyMove(move, true);
    }
    
    /**
     * 应用走棋
     * @param move 走棋对象
     * @param animate 是否播放动画
     */
    public void applyMove(MoveOnBoard move, boolean animate) {
        if (board == null || move == null) return;
        
        Platform.runLater(() -> {
            if (animate) {
                animateMove(move, () -> {
                    board.move(move);
                    refreshDisplay();
                    if (onMoveAnimationComplete != null) {
                        onMoveAnimationComplete.accept(move);
                    }
                });
            } else {
                board.move(move);
                refreshDisplay();
            }
        });
    }
    
    /**
     * 应用远程走棋（使用坐标）
     * @param fromX 起始X
     * @param fromY 起始Y
     * @param toX 目标X
     * @param toY 目标Y
     * @param animate 是否播放动画
     */
    public void applyMove(int fromX, int fromY, int toX, int toY, boolean animate) {
        if (board == null) return;
        
        PieceOnBoard piece = board.at(fromX, fromY);
        if (piece != null) {
            MoveOnBoard move = new MoveOnBoard(piece, new Location(toX, toY));
            applyMove(move, animate);
        }
    }
    
    /**
     * 应用悔棋（从 FEN 码恢复棋盘状态）
     * @param fen 悔棋后的棋盘状态
     */
    public void applyUndo(FENCode fen) {
        Platform.runLater(() -> {
            if (board != null) {
                fen.decodeToBoard(board);
            } else {
                board = new Board(fen);
            }
            clearSelection();
            refreshDisplay();
        });
    }
    
    /**
     * 应用悔棋（从 FEN 字符串恢复）
     * @param fenString FEN 字符串
     */
    public void applyUndo(String fenString) {
        applyUndo(new FENCode(fenString));
    }
    
    /**
     * 显示将军动画
     * @param sideInCheck 被将军的一方
     */
    public void showCheckAnimation(Side sideInCheck) {
        if (board == null) return;
        
        Platform.runLater(() -> {
            ArrayList<Location> kingLocations = board.findLocation(General.$, sideInCheck);
            if (!kingLocations.isEmpty()) {
                Location kingLoc = kingLocations.getFirst();
                ImageView kingView = pieceViews.get(kingLoc);
                if (kingView != null) {
                    playKingFlashAnimation(kingView);
                }
            }
        });
    }
    
    /**
     * 高亮被将军的将帅
     * @param sideInCheck 被将军的一方
     */
    public void highlightCheck(Side sideInCheck) {
        if (board == null) return;
        
        ArrayList<Location> kingLocations = board.findLocation(General.$, sideInCheck);
        if (!kingLocations.isEmpty()) {
            Location kingLoc = kingLocations.getFirst();
            ImageView kingView = pieceViews.get(kingLoc);
            if (kingView != null) {
                DropShadow redGlow = new DropShadow();
                redGlow.setColor(Color.RED);
                redGlow.setRadius(15);
                redGlow.setSpread(0.5);
                kingView.setEffect(redGlow);
            }
        }
    }
    
    // ==================== 交互控制 ====================
    
    /**
     * 设置是否允许用户交互
     * @param interactive 是否允许交互
     * @param playableSide 允许操作的一方（null 表示双方都可操作）
     */
    public void setInteractive(boolean interactive, Side playableSide) {
        this.interactive.set(interactive);
        this.playableSide.set(playableSide);
        
        if (!interactive) {
            clearSelection();
        }
    }
    
    /**
     * 设置是否允许用户交互（双方都可操作）
     */
    public void setInteractive(boolean interactive) {
        setInteractive(interactive, null);
    }
    
    public boolean isInteractive() {
        return interactive.get();
    }
    
    public BooleanProperty interactiveProperty() {
        return interactive;
    }
    
    public Side getPlayableSide() {
        return playableSide.get();
    }
    
    public ObjectProperty<Side> playableSideProperty() {
        return playableSide;
    }
    
    /**
     * 禁用所有交互（游戏结束时调用）
     */
    public void disableInteraction() {
        setInteractive(false);
        pieceViews.values().forEach(view -> view.setOnMouseClicked(null));
    }
    
    // ==================== 事件回调设置 ====================
    
    /**
     * 设置走棋请求回调（用户选择走棋后触发）
     */
    public void setOnMoveRequest(Consumer<MoveOnBoard> callback) {
        this.onMoveRequest = callback;
    }
    
    /**
     * 设置棋子选中回调
     */
    public void setOnPieceSelected(Consumer<PieceOnBoard> callback) {
        this.onPieceSelected = callback;
    }
    
    /**
     * 设置走棋动画完成回调
     */
    public void setOnMoveAnimationComplete(Consumer<MoveOnBoard> callback) {
        this.onMoveAnimationComplete = callback;
    }
    
    // ==================== 内部渲染逻辑 ====================
    
    /**
     * 刷新棋盘显示
     */
    public void refreshDisplay() {
        if (board == null) return;
        
        Platform.runLater(() -> {
            // 清除旧的棋子视图
            getChildren().removeIf(node -> 
                node instanceof ImageView && node != boardBackground);
            getChildren().removeIf(node -> 
                node.getStyleClass().contains("legal-move-indicator"));
            pieceViews.clear();
            
            // 渲染所有棋子
            for (Side side : Side.values()) {
                ArrayList<PieceOnBoard> pieces = board.getOnBoardPieces(side);
                for (PieceOnBoard pob : pieces) {
                    if (pob != null && pob.isAlive()) {
                        ImageView view = createPieceView(pob);
                        placePieceView(view, pob.getLocation());
                        pieceViews.put(pob.getLocation(), view);
                        getChildren().add(view);
                    }
                }
            }
            
            // 检查将军状态
            checkAndHighlightCheck();
        });
    }
    
    private ImageView createPieceView(PieceOnBoard pob) {
        ResID resId = getResId(pob);
        Image image = ResourcesManager.getInstance().getImage(resId);
        
        ImageView view = new ImageView(image);
        view.setFitWidth(CELL_WIDTH * 0.8);
        view.setFitHeight(CELL_HEIGHT * 0.8);
        view.getStyleClass().add("chess-piece");
        
        // 设置交互事件
        view.setOnMouseClicked(e -> {
            if (!interactive.get() || isAnimating) return;
            handlePieceClick(pob, view);
        });
        
        return view;
    }
    
    private void placePieceView(ImageView view, Location loc) {
        double offsetX = (CELL_WIDTH - view.getFitWidth()) / 2;
        double offsetY = (CELL_HEIGHT - view.getFitHeight()) / 2;
        view.setLayoutX(loc.getX() * CELL_WIDTH + offsetX);
        view.setLayoutY(loc.getY() * CELL_HEIGHT + offsetY);
    }
    
    private ResID getResId(PieceOnBoard pob) {
        if (pob == null) return ResID.rG;
        
        Piece pieceType = pob.getPieceT();
        boolean isRed = pob.getSide() == Side.RED;
        
        // 使用 pattern matching switch 匹配棋子类型
        if (pieceType == General.$) return isRed ? ResID.rG : ResID.bG;
        if (pieceType == Advisor.$) return isRed ? ResID.rA : ResID.bA;
        if (pieceType == Elephant.$) return isRed ? ResID.rB : ResID.bB;
        if (pieceType == Horse.$) return isRed ? ResID.rD : ResID.bD;
        if (pieceType == Chariot.$) return isRed ? ResID.rE : ResID.bE;
        if (pieceType == Cannon.$) return isRed ? ResID.rF : ResID.bF;
        if (pieceType == Soldier.$) return isRed ? ResID.rC : ResID.bC;
        return isRed ? ResID.rG : ResID.bG;
    }
    
    private void checkAndHighlightCheck() {
        for (Side side : Side.values()) {
            if (isKingInCheck(side)) {
                highlightCheck(side);
            }
        }
    }
    
    private boolean isKingInCheck(Side side) {
        if (board == null) return false;
        
        ArrayList<Location> kingLocations = board.findLocation(General.$, side);
        if (kingLocations.isEmpty()) return false;
        
        Location kingLoc = kingLocations.getFirst();
        Side opponentSide = side.opposite();
        ArrayList<PieceOnBoard> opponentPieces = board.getOnBoardPieces(opponentSide);
        
        for (PieceOnBoard opponent : opponentPieces) {
            for (MoveOnBoard move : opponent.legalMoves()) {
                if (move.to.equals(kingLoc)) {
                    return true;
                }
            }
        }
        return false;
    }
    
    // ==================== 交互逻辑 ====================
    
    private void handlePieceClick(PieceOnBoard pob, ImageView view) {
        Side currentPlayable = playableSide.get();
        
        // 检查是否可以操作该棋子
        if (currentPlayable != null && pob.getSide() != currentPlayable) {
            // 如果点击的是对方棋子，尝试作为走棋目标
            if (selectedPiece != null) {
                tryMoveToLocation(pob.getLocation());
            }
            return;
        }
        
        // 如果已选中同一棋子，取消选中
        if (selectedPiece == pob) {
            clearSelection();
            return;
        }
        
        // 选中新棋子
        selectPiece(pob, view);
    }
    
    private void selectPiece(PieceOnBoard pob, ImageView view) {
        clearSelection();
        selectedPiece = pob;
        view.getStyleClass().add("selected");
        showLegalMoves(pob);
        setupBoardClickHandler();
        
        if (onPieceSelected != null) {
            onPieceSelected.accept(pob);
        }
    }
    
    private void showLegalMoves(PieceOnBoard pob) {
        ArrayList<MoveOnBoard> legalMoves = pob.legalMoves();
        
        for (MoveOnBoard move : legalMoves) {
            Location to = move.to;
            Circle indicator = new Circle(12);
            indicator.getStyleClass().add("legal-move-indicator");
            
            // 不同颜色区分吃子和移动
            boolean isCapture = board.at(to) != null;
            indicator.setFill(isCapture 
                ? Color.rgb(220, 53, 69, 0.7)   // 红色 - 吃子
                : Color.rgb(76, 175, 80, 0.6)); // 绿色 - 移动
            
            double centerX = to.getX() * CELL_WIDTH + CELL_WIDTH / 2.0;
            double centerY = to.getY() * CELL_HEIGHT + CELL_HEIGHT / 2.0;
            indicator.setLayoutX(centerX);
            indicator.setLayoutY(centerY);
            
            getChildren().add(indicator);
        }
    }
    
    private void setupBoardClickHandler() {
        setOnMouseClicked(e -> {
            if (selectedPiece == null || !interactive.get()) return;
            
            int targetX = (int) (e.getX() / CELL_WIDTH);
            int targetY = (int) (e.getY() / CELL_HEIGHT);
            
            if (!Board.inBounds(targetX, targetY)) {
                clearSelection();
                return;
            }
            
            Location targetLoc = new Location(targetX, targetY);
            tryMoveToLocation(targetLoc);
        });
    }
    
    private void tryMoveToLocation(Location targetLoc) {
        if (selectedPiece == null) return;
        
        // 检查是否是合法走步
        ArrayList<MoveOnBoard> legalMoves = selectedPiece.legalMoves();
        MoveOnBoard validMove = null;
        for (MoveOnBoard move : legalMoves) {
            if (move.to.equals(targetLoc)) {
                validMove = move;
                break;
            }
        }
        
        if (validMove != null) {
            // 触发走棋请求回调
            if (onMoveRequest != null) {
                onMoveRequest.accept(validMove);
            }
            clearSelection();
        } else {
            // 检查是否点击了己方其他棋子
            PieceOnBoard clickedPiece = board.at(targetLoc);
            Side currentPlayable = playableSide.get();
            if (clickedPiece != null && 
                (currentPlayable == null || clickedPiece.getSide() == currentPlayable)) {
                ImageView clickedView = pieceViews.get(targetLoc);
                if (clickedView != null) {
                    selectPiece(clickedPiece, clickedView);
                }
            } else {
                clearSelection();
            }
        }
    }
    
    /**
     * 清除选中状态和合法走步提示
     */
    public void clearSelection() {
        selectedPiece = null;
        pieceViews.values().forEach(view -> view.getStyleClass().remove("selected"));
        getChildren().removeIf(node -> 
            node.getStyleClass().contains("legal-move-indicator"));
        setOnMouseClicked(null);
    }
    
    // ==================== 动画效果 ====================
    
    private void animateMove(MoveOnBoard move, Runnable onComplete) {
        ImageView pieceView = pieceViews.get(move.from);
        if (pieceView == null) {
            onComplete.run();
            return;
        }
        
        isAnimating = true;
        
        // 计算目标位置
        double targetX = move.to.getX() * CELL_WIDTH + (CELL_WIDTH - pieceView.getFitWidth()) / 2;
        double targetY = move.to.getY() * CELL_HEIGHT + (CELL_HEIGHT - pieceView.getFitHeight()) / 2;
        
        // 创建平移动画
        TranslateTransition transition = new TranslateTransition(Duration.millis(200), pieceView);
        transition.setToX(targetX - pieceView.getLayoutX());
        transition.setToY(targetY - pieceView.getLayoutY());
        
        transition.setOnFinished(e -> {
            isAnimating = false;
            onComplete.run();
        });
        
        transition.play();
    }
    
    private void playKingFlashAnimation(ImageView kingView) {
        Timeline flash = new Timeline(
            new KeyFrame(Duration.ZERO, new KeyValue(kingView.opacityProperty(), 1.0)),
            new KeyFrame(Duration.millis(200), new KeyValue(kingView.opacityProperty(), 0.3)),
            new KeyFrame(Duration.millis(400), new KeyValue(kingView.opacityProperty(), 1.0))
        );
        flash.setCycleCount(3);
        flash.play();
    }
    
    // ==================== 静态工厂方法 ====================
    
    /**
     * 创建只读棋盘（用于历史回放）
     */
    public static GamePane readOnly(Board board) {
        GamePane pane = new GamePane(board);
        pane.setInteractive(false);
        return pane;
    }
    
    /**
     * 创建只读棋盘（从 FEN 码）
     */
    public static GamePane readOnly(FENCode fen) {
        return readOnly(new Board(fen));
    }
    
    /**
     * 创建初始棋盘
     */
    public static GamePane initial() {
        return new GamePane(new Board(Board.INITIAL_CODE));
    }
}
