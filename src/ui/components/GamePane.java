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

    private static final double ASPECT_RATIO = 9.0 / 10.0;
    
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

    public GamePane() {
        initialize();
    }

    public GamePane(Board board) {
        this();
        setBoard(board);
    }

    private void initialize() {
        setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);
        setMinSize(100, 100);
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
    private void layoutBoard() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) return;
        double targetW = w;
        double targetH = targetW / ASPECT_RATIO;
        if (targetH > h) {
            targetH = h;
            targetW = targetH * ASPECT_RATIO;
        }
        
        double offsetX = (w - targetW) / 2.0;
        double offsetY = (h - targetH) / 2.0;
        
        boardBackground.setFitWidth(targetW);
        boardBackground.setFitHeight(targetH);
        boardBackground.setLayoutX(offsetX);
        boardBackground.setLayoutY(offsetY);
        
        refreshDisplay();
    }
    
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
    
    private double getBoardOffsetX() {
        double w = getWidth();
        double actualW = getActualBoardWidth();
        return (w - actualW) / 2.0;
    }
    
    private double getBoardOffsetY() {
        double h = getHeight();
        double actualH = getActualBoardHeight();
        return (h - actualH) / 2.0;
    }
    
    private double getCellWidth() {
        return getActualBoardWidth() / 9.0;
    }
    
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
            ArrayList<Location> generalLocations = board.findLocation(General.$, sideInCheck);
            if (!generalLocations.isEmpty()) {
                Location generalLoc = generalLocations.getFirst();
                ImageView generalView = pieceViews.get(generalLoc);
                if (generalView != null) {
                    playGeneralFlashAnimation(generalView);
                }
            }
        });
    }

    public void highlightCheck(Side sideInCheck) {
        if (board == null)
            return;

        ArrayList<Location> generalLocations = board.findLocation(General.$, sideInCheck);
        if (!generalLocations.isEmpty()) {
            Location generalLoc = generalLocations.getFirst();
            ImageView generalView = pieceViews.get(generalLoc);
            if (generalView != null) {
                DropShadow redGlow = new DropShadow();
                redGlow.setColor(Color.RED);
                redGlow.setRadius(15);
                redGlow.setSpread(0.5);
                generalView.setEffect(redGlow);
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
        
        view.setFitWidth(cellW * 0.8);
        view.setFitHeight(cellH * 0.8);
        
        double offsetX = (cellW - view.getFitWidth()) / 2;
        double offsetY = (cellH - view.getFitHeight()) / 2;
        view.setLayoutX(boardOffsetX + loc.getX() * cellW + offsetX);
        view.setLayoutY(boardOffsetY + loc.getY() * cellH + offsetY);
    }

    private void checkAndHighlightCheck() {
        for (Side side : Side.values()) {
            if (isOnCheck(side)) {
                highlightCheck(side);
            }
        }
    }

    public boolean isOnCheck(Side side) {
        return Verdict.isOnCheck(board, side);
    }
    
    public boolean isCheckmate(Side side) {
        return Verdict.isOnCheck(board, side) && Verdict.isStale (board, side);
    }
    
    public boolean isStalemate(Side side) {
        return !Verdict.isOnCheck(board, side) && Verdict.isStale (board, side);
    }

    private void handlePieceClick(PieceOnBoard pob, ImageView view) {
        Side currentPlayable = playableSide.get();

        if (currentPlayable != null && pob.getSide() != currentPlayable) {
            if (selectedPiece != null)
                tryMoveToLocation(pob.getLocation());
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
                indicator.getStyleClass().addAll("legal-move-indicator", "illegal-move-indicator");
                indicator.setFill(Color.RED);
                indicator.setStroke(Color.BLACK);
                indicator.setStrokeWidth(2);
                illegalMoveLocations.add(to);
            } else {
                // 合法走步
                indicator.getStyleClass().add("legal-move-indicator");
                if (isCapture) {
                    indicator.getStyleClass().add("capture-move");
                    indicator.setFill(Color.ORANGE); // 橙色 - 吃子
                } else {
                    indicator.getStyleClass().add("safe-move");
                    indicator.setFill(Color.GREEN); // 绿色 - 移动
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
        
        if (illegalMoveLocations.contains(targetLoc)) {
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

    private void playGeneralFlashAnimation(ImageView generalView) {
        Timeline flash = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(generalView.opacityProperty(), 1.0)),
                new KeyFrame(Duration.millis(200), new KeyValue(generalView.opacityProperty(), 0.3)),
                new KeyFrame(Duration.millis(400), new KeyValue(generalView.opacityProperty(), 1.0)));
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
