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

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import ui.ResourcesManager;

public class GamePane extends AnchorPane {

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
        setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);
        setMinSize(BOARD_WIDTH, BOARD_HEIGHT);
        setMaxSize(BOARD_WIDTH, BOARD_HEIGHT);
        setupBoardBackground();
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
            System.err.println("无法加载棋盘背景图片: " + e.getMessage());
        }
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
        view.setFitWidth(CELL_WIDTH * 0.8);
        view.setFitHeight(CELL_HEIGHT * 0.8);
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
        double offsetX = (CELL_WIDTH - view.getFitWidth()) / 2;
        double offsetY = (CELL_HEIGHT - view.getFitHeight()) / 2;
        view.setLayoutX(loc.getX() * CELL_WIDTH + offsetX);
        view.setLayoutY(loc.getY() * CELL_HEIGHT + offsetY);
    }

    private void checkAndHighlightCheck() {
        for (Side side : Side.values()) {
            if (isKingInCheck(side)) {
                highlightCheck(side);
            }
        }
    }

    private boolean isKingInCheck(Side side) {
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

    private void showLegalMoves(PieceOnBoard pob) {
        ArrayList<MoveOnBoard> legalMoves = pob.legalMoves();

        for (MoveOnBoard move : legalMoves) {
            Location to = move.to;
            Circle indicator = new Circle(12);
            indicator.getStyleClass().add("legal-move-indicator");

            // 不同颜色区分吃子和移动
            boolean isCapture = board.at(to) != null;
            indicator.setFill(isCapture
                    ? Color.rgb(220, 53, 69, 0.7) // 红色 - 吃子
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
            if (selectedPiece == null || !interactive.get())
                return;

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
        if (selectedPiece == null)
            return;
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

    public void clearSelection() {
        selectedPiece = null;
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

        double targetX = move.to.getX() * CELL_WIDTH + (CELL_WIDTH - pieceView.getFitWidth()) / 2;
        double targetY = move.to.getY() * CELL_HEIGHT + (CELL_HEIGHT - pieceView.getFitHeight()) / 2;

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
