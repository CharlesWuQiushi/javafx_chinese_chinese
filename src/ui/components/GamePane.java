package ui.components;

import core.*;
import javafx.animation.*;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import ui.Main;
import ui.ResourcesManager;

public class GamePane extends Pane {

    // 比例常量：9:10 宽高比
    private static final double ASPECT_RATIO = 9.0 / 10.0;
    
    // 默认尺寸（用于计算相对位置）
    public static final int BOARD_WIDTH = 600;
    public static final int BOARD_HEIGHT = 700;
    public static final int CELL_WIDTH = BOARD_WIDTH / 9;
    public static final int CELL_HEIGHT = BOARD_HEIGHT / 10;

    private Board board;
    private final Map<Location, ImageView> pieceViews = new ConcurrentHashMap<>();
    private final ImageView boardBackground = new ImageView();
    private PieceOnBoard selectedPiece;
    private boolean isAnimating = false;

    private final BooleanProperty interactive = new SimpleBooleanProperty(false);
    private final ObjectProperty<Side> playableSide = new SimpleObjectProperty<>(null);

    private Consumer<MoveOnBoard> onMoveRequest;
    private Consumer<PieceOnBoard> onPieceSelected;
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
        // 不再固定尺寸，允许父容器决定大小
        setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);
        setMinSize(100, 100);  // 最小尺寸防止过小
        setupBoardBackground();
        getStyleClass().add("game-pane");
        
        // 监听尺寸变化，重新布局
        widthProperty().addListener((o, oldV, newV) -> layoutBoard());
        heightProperty().addListener((o, oldV, newV) -> layoutBoard());
    }

    private void setupBoardBackground() {
        try {
            Image boardImage = ResourcesManager.CHESSBOARD_BG;
            boardBackground.setImage(boardImage);
            boardBackground.setPreserveRatio(true);
            getChildren().add(boardBackground);
        } catch (Exception e) {
            System.err.println("无法加载棋盘背景图片: " + e.getMessage());
        }
    }
    
    /** 重新布局棋盘 */
    private void layoutBoard() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return;
        
        // 计算保持 9:10 宽高比的最大尺寸
        double targetW = w;
        double targetH = targetW / ASPECT_RATIO;
        if (targetH > h) {
            targetH = h;
            targetW = targetH * ASPECT_RATIO;
        }
        
        // 居中偏移
        double offsetX = (w - targetW) / 2.0;
        double offsetY = (h - targetH) / 2.0;
        
        // 更新背景图
        boardBackground.setFitWidth(targetW);
        boardBackground.setFitHeight(targetH);
        boardBackground.setLayoutX(offsetX);
        boardBackground.setLayoutY(offsetY);
        
        // 重新布局棋子
        refreshDisplay();
    }
    
    /** 获取当前实际棋盘宽度 */
    private double getActualBoardWidth() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return BOARD_WIDTH;
        
        double targetW = w;
        double targetH = targetW / ASPECT_RATIO;
        if (targetH > h) {
            targetH = h;
            targetW = targetH * ASPECT_RATIO;
        }
        return targetW;
    }
    
    /** 获取当前实际棋盘高度 */
    private double getActualBoardHeight() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return BOARD_HEIGHT;
        
        double targetW = w;
        double targetH = targetW / ASPECT_RATIO;
        if (targetH > h) {
            targetH = h;
            targetW = targetH * ASPECT_RATIO;
        }
        return targetH;
    }
    
    /** 获取棋盘左上角X偏移 */
    private double getBoardOffsetX() {
        double w = getWidth();
        double actualW = getActualBoardWidth();
        return (w - actualW) / 2.0;
    }
    
    /** 获取棋盘左上角Y偏移 */
    private double getBoardOffsetY() {
        double h = getHeight();
        double actualH = getActualBoardHeight();
        return (h - actualH) / 2.0;
    }
    
    /** 获取当前格子宽度 */
    private double getCellWidth() {
        return getActualBoardWidth() / 9.0;
    }
    
    /** 获取当前格子高度 */
    private double getCellHeight() {
        return getActualBoardHeight() / 10.0;
    }

    public void setBoard(Board board) {
        this.board = board;
        clearSelection();
        refreshDisplay();
    }

    public void setBoard(FENCode fen) {
        setBoard(new Board(fen));
    }

    public void setBoard(String fenString) {
        setBoard(new FENCode(fenString));
    }

    public Board getBoard() {
        return board;
    }

    public void applyMove(MoveOnBoard move) {
        applyMove(move, true);
    }

    public void applyMove(MoveOnBoard move, boolean animate) {
        if (board == null || move == null)
            return;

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

    public void applyMove(int fromX, int fromY, int toX, int toY, boolean animate) {
        if (board == null)
            return;

        PieceOnBoard piece = board.at(fromX, fromY);
        if (piece != null) {
            MoveOnBoard move = new MoveOnBoard(piece, new Location(toX, toY));
            applyMove(move, animate);
        }
    }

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

    public void applyUndo(String fenString) {
        applyUndo(new FENCode(fenString));
    }

    public void showCheckAnimation(Side sideInCheck) {
        if (board == null)
            return;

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

    public void highlightCheck(Side sideInCheck) {
        if (board == null)
            return;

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

    public void setInteractive(boolean interactive, Side playableSide) {
        this.interactive.set(interactive);
        this.playableSide.set(playableSide);

        if (!interactive) {
            clearSelection();
        }
    }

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

    public void disableInteraction() {
        setInteractive(false);
        pieceViews.values().forEach(view -> view.setOnMouseClicked(null));
    }

    public void setOnMoveRequest(Consumer<MoveOnBoard> callback) {
        this.onMoveRequest = callback;
    }

    public void setOnPieceSelected(Consumer<PieceOnBoard> callback) {
        this.onPieceSelected = callback;
    }

    public void setOnMoveAnimationComplete(Consumer<MoveOnBoard> callback) {
        this.onMoveAnimationComplete = callback;
    }

    public void refreshDisplay() {
        if (board == null)
            return;

        Platform.runLater(() -> {
            getChildren().removeIf(node -> node instanceof ImageView && node != boardBackground);
            getChildren().removeIf(node -> node.getStyleClass().contains("legal-move-indicator"));
            pieceViews.clear();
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
            checkAndHighlightCheck();
        });
    }

    private ImageView createPieceView(PieceOnBoard pob) {
        Image image = ResourcesManager.getImage(pob);

        ImageView view = new ImageView(image);
        view.setFitWidth(getCellWidth() * 0.8);
        view.setFitHeight(getCellHeight() * 0.8);
        view.getStyleClass().add("chess-piece");

        // 设置交互事件
        view.setOnMouseClicked(e -> {
            if (!interactive.get() || isAnimating)
                return;
            handlePieceClick(pob, view);
        });

        return view;
    }

    private void placePieceView(ImageView view, Location loc) {
        double cellW = getCellWidth();
        double cellH = getCellHeight();
        double boardOffsetX = getBoardOffsetX();
        double boardOffsetY = getBoardOffsetY();
        
        // 更新棋子尺寸
        view.setFitWidth(cellW * 0.8);
        view.setFitHeight(cellH * 0.8);
        
        double offsetX = (cellW - view.getFitWidth()) / 2;
        double offsetY = (cellH - view.getFitHeight()) / 2;
        view.setLayoutX(boardOffsetX + loc.getX() * cellW + offsetX);
        view.setLayoutY(boardOffsetY + loc.getY() * cellH + offsetY);
    }

    private void checkAndHighlightCheck() {
        for (Side side : Side.values()) {
            if (isKingInCheck(side)) {
                highlightCheck(side);
            }
        }
    }

    /** 检查指定方的将是否被将军 */
    public boolean isKingInCheck(Side side) {
        if (board == null)
            return false;

        ArrayList<Location> kingLocations = board.findLocation(General.$, side);
        if (kingLocations.isEmpty())
            return false;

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
    
    /** 检查指定方是否被将死（无合法走步且被将军） */
    public boolean isCheckmate(Side side) {
        if (board == null) return false;
        if (!isKingInCheck(side)) return false;
        
        // 检查是否有任何合法走步
        for (PieceOnBoard piece : board.getOnBoardPieces(side)) {
            if (!piece.legalMoves().isEmpty()) {
                return false;
            }
        }
        return true;
    }
    
    /** 检查指定方是否被困毙（无合法走步但未被将军） */
    public boolean isStalemate(Side side) {
        if (board == null) return false;
        if (isKingInCheck(side)) return false;
        
        // 检查是否有任何合法走步
        for (PieceOnBoard piece : board.getOnBoardPieces(side)) {
            if (!piece.legalMoves().isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private void handlePieceClick(PieceOnBoard pob, ImageView view) {
        Side currentPlayable = playableSide.get();

        if (currentPlayable != null && pob.getSide() != currentPlayable) {
            if (selectedPiece != null) {
                tryMoveToLocation(pob.getLocation());
            }
            return;
        }
        if (selectedPiece == pob) {
            clearSelection();
            return;
        }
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

    // 存储禁手走步位置，用于点击时警告
    private final Set<Location> illegalMoveLocations = new HashSet<>();

    private void showLegalMoves(PieceOnBoard pob) {
        illegalMoveLocations.clear();
    
        var allMoves = pob.legalMoves();
        double cellW = getCellWidth();
        double cellH = getCellHeight();
        double boardOffsetX = getBoardOffsetX();
        double boardOffsetY = getBoardOffsetY();

        for (MoveOnBoard move : allMoves) {
            Location to = move.to;
            boolean isSuicide = move.verdict == Verdict.SUICIDE;
            boolean isCapture = move.captured != null;

            Circle indicator = new Circle(cellW * 0.18);
            double centerX = boardOffsetX + to.getX() * cellW + cellW / 2.0;
            double centerY = boardOffsetY + to.getY() * cellH + cellH / 2.0;
            indicator.setLayoutX(centerX);
            indicator.setLayoutY(centerY);

            if (isSuicide) {
                // 禁手走步 - 红色警告
                indicator.getStyleClass().addAll("legal-move-indicator", "illegal-move-indicator");
                indicator.setFill(Color.rgb(220, 53, 69, 0.5));
                indicator.setStroke(Color.rgb(220, 53, 69, 0.9));
                indicator.setStrokeWidth(2);
                illegalMoveLocations.add(to);
            } else {
                // 合法走步
                indicator.getStyleClass().add("legal-move-indicator");
                if (isCapture) {
                    indicator.getStyleClass().add("capture-move");
                    indicator.setFill(Color.rgb(255, 152, 0, 0.7)); // 橙色 - 吃子
                } else {
                    indicator.getStyleClass().add("safe-move");
                    indicator.setFill(Color.rgb(76, 175, 80, 0.7)); // 绿色 - 移动
                }
                indicator.setStroke(Color.WHITE);
                indicator.setStrokeWidth(1.5);
            }

            getChildren().add(indicator);
        }
    }

    private void setupBoardClickHandler() {
        setOnMouseClicked(e -> {
            if (selectedPiece == null || !interactive.get())
                return;

            double cellW = getCellWidth();
            double cellH = getCellHeight();
            double boardOffsetX = getBoardOffsetX();
            double boardOffsetY = getBoardOffsetY();
            
            int targetX = (int) ((e.getX() - boardOffsetX) / cellW);
            int targetY = (int) ((e.getY() - boardOffsetY) / cellH);

            if (!Board.inBounds(targetX, targetY)) {
                clearSelection();
                return;
            }

            Location targetLoc = new Location(targetX, targetY);
            tryMoveToLocation(targetLoc);
        });
    }

    private void tryMoveToLocation(Location targetLoc) {
        if (selectedPiece == null)
            return;
        
        // 检查是否是禁手位置
        if (illegalMoveLocations.contains(targetLoc)) {
            // 弹出警告对话框
            showIllegalMoveWarning(targetLoc);
            return;
        }
        
        ArrayList<MoveOnBoard> legalMoves = selectedPiece.legalMoves();
        MoveOnBoard validMove = null;
        for (MoveOnBoard move : legalMoves) {
            if (move.to.equals(targetLoc)) {
                validMove = move;
                break;
            }
        }

        if (validMove != null) {
            if (onMoveRequest != null) {
                onMoveRequest.accept(validMove);
            }
            clearSelection();
        } else {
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

    private void showIllegalMoveWarning(Location targetLoc) {
        ModernDialog.showWarning(
                Main.getPrimaryStage(),
                "禁手棋",
                "您选择的走步属于送将。请选择其他走步。"
        );
    }

    public void clearSelection() {
        selectedPiece = null;
        illegalMoveLocations.clear();
        pieceViews.values().forEach(view -> view.getStyleClass().remove("selected"));
        getChildren().removeIf(node -> node.getStyleClass().contains("legal-move-indicator"));
        setOnMouseClicked(null);
    }

    private void animateMove(MoveOnBoard move, Runnable onComplete) {
        ImageView pieceView = pieceViews.get(move.from);
        if (pieceView == null) {
            onComplete.run();
            return;
        }

        isAnimating = true;

        double cellW = getCellWidth();
        double cellH = getCellHeight();
        double targetX = move.to.getX() * cellW + (cellW - pieceView.getFitWidth()) / 2 + getBoardOffsetX();
        double targetY = move.to.getY() * cellH + (cellH - pieceView.getFitHeight()) / 2 + getBoardOffsetY();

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
                new KeyFrame(Duration.millis(400), new KeyValue(kingView.opacityProperty(), 1.0)));
        flash.setCycleCount(3);
        flash.play();
    }

    public static GamePane readOnly(Board board) {
        GamePane pane = new GamePane(board);
        pane.setInteractive(false);
        return pane;
    }

    public static GamePane readOnly(FENCode fen) {
        return readOnly(new Board(fen));
    }

    public static GamePane initial() {
        return new GamePane(new Board(Board.INITIAL_CODE));
    }
}
