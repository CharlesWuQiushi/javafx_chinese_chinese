package ui;

import core.*;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.control.Alert;
import session.Session;
import java.util.ArrayList;
import java.util.List;

public class ChessboardController {

    @FXML private GridPane chessboardGrid;

    private Board board;
    private Session session;
    private Piece selectedPiece;
    private int selectedRow = -1;
    private int selectedCol = -1;
    private List<ImageView> highlightViews = new ArrayList<>();

    @FXML
    public void initialize() {
        board = new Board();
        session = new Session();
        addChessboardBackground();
        setupCellListeners();
        setupChessboard();
    }
    private void addChessboardBackground() {
        ImageView background = new ImageView(ResourcesManager.getInstance().get_image(ResID.Img_Background));
        background.setFitWidth(540);
        background.setFitHeight(600);
        GridPane.setMargin(background, new Insets(550, 0, 0, 0));
        chessboardGrid.getChildren().add(0, background);
        chessboardGrid.setPrefWidth(750);
        chessboardGrid.setPrefHeight(600+550);
    }


    private void setupChessboard() {
        chessboardGrid.getChildren().removeIf(node -> {
            if (node instanceof ImageView) {
                Integer rowIndex = GridPane.getRowIndex(node);
                return rowIndex != null && rowIndex >= 0 && rowIndex < Board.HEIGHT;
            }
            return false;

        });


        for (int row = 0; row < Board.HEIGHT; row++) {
            for (int col = 0; col < Board.WIDTH; col++) {
                Piece piece = board.at(col, row);
                if (piece != null&&piece.isAlive()) {
                    ImageView pieceView = createPieceView(piece);
                    chessboardGrid.add(pieceView, col, row);
                    addPieceClickListener(pieceView, piece, row, col);
                }
            }
        }
    }

    private void setupCellListeners() {
        for (int row = 0; row < Board.HEIGHT; row++) {
            for (int col = 0; col < Board.WIDTH; col++) {
                final int currentRow = row;
                final int currentCol = col;

                Pane cell = new Pane();
                cell.setMouseTransparent(false);
                cell.setPrefSize(60, 60);
                cell.setOnMouseClicked(e -> handleCellClick(currentRow, currentCol));
                chessboardGrid.add(cell, currentCol, currentRow);
            }
        }
    }

    private ImageView createPieceView(Piece piece) {
        ResID resId = getPieceResId(piece);
        ImageView view = new ImageView(ResourcesManager.getInstance().get_image(resId));
        view.setFitWidth(50);
        view.setFitHeight(50);
        return view;
    }

    private ResID getPieceResId(Piece piece) {
        String className = piece.getClass().getSimpleName();
        if (piece.getSide() == Side.RED) {
            switch (className) {
                case "General": return ResID.rA;
                case "Advisor": return ResID.rB;
                case "Elephant": return ResID.rC;
                case "Horse": return ResID.rD;
                case "Chariot": return ResID.rE;
                case "Cannon": return ResID.rF;
                case "Soldier": return ResID.rG;
            }
        } else {
            switch (className) {
                case "General": return ResID.bA;
                case "Advisor": return ResID.bB;
                case "Elephant": return ResID.bC;
                case "Horse": return ResID.bD;
                case "Chariot": return ResID.bE;
                case "Cannon": return ResID.bF;
                case "Soldier": return ResID.bG;
            }
        }
        return null;
    }

    private void addPieceClickListener(ImageView view, Piece piece, int row, int col) {
        view.setOnMouseClicked(e -> {
            if (piece.getSide() == session.getTurn()) {
                selectPiece(piece, row, col);
            }
            e.consume();
        });
    }

    private void selectPiece(Piece piece, int row, int col) {
        clearHighlights();
        selectedPiece = piece;
        selectedRow = row;
        selectedCol = col;

        ImageView selectFrame = createHighlight(ResID.selected_frame);
        chessboardGrid.add(selectFrame, col, row);
        highlightViews.add(selectFrame);

        showPossibleMoves(piece);
    }

    private void showPossibleMoves(Piece piece) {
        List<Location> moves = piece.legalDests(board);
        for (Location loc : moves) {
            ImageView moveFrame = createHighlight(ResID.reachable_frame);
            chessboardGrid.add(moveFrame, loc.x, loc.y);
            highlightViews.add(moveFrame);
        }
    }

    private ImageView createHighlight(ResID resId) {
        ImageView view = new ImageView(ResourcesManager.getInstance().get_image(resId));
        view.setFitWidth(50);
        view.setFitHeight(50);
        return view;
    }

    private void handleCellClick(int row, int col) {
        if (selectedPiece == null) return;

        Location dest = new Location(col, row);
        Piece targetPiece = board.at(dest);
        if (targetPiece != null && targetPiece.getSide() == selectedPiece.getSide()) {
            selectPiece(targetPiece, row, col);
            return;
        }

        Object result = session.move(selectedPiece, dest);

        if (result instanceof Move) {
            board = session.getCurrentBoard();
            clearHighlights();
            setupChessboard();
            checkGameOver();
        }
    }

    private void clearHighlights() {
        chessboardGrid.getChildren().removeAll(highlightViews);
        highlightViews.clear();
        selectedPiece = null;
    }

    private void checkGameOver() {
        boolean redAlive = false, blackAlive = false;
        for (int row = 0; row < Board.HEIGHT; row++) {
            for (int col = 0; col < Board.WIDTH; col++) {
                Piece p = board.at(col, row);
                if (p instanceof General) {
                    if (p.getSide() == Side.RED) redAlive = true;
                    else blackAlive = true;
                }
            }
        }

        if (!redAlive) showAlert("游戏结束", "黑方胜利！红方帅被吃掉");
        else if (!blackAlive) showAlert("游戏结束", "红方胜利！黑方将被吃掉");
    }

    private void showAlert(String title, String msg) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setContentText(msg);
        alert.showAndWait();
    }


    @FXML
    public void handleRestart(ActionEvent e) {
        board = new Board();
        session = new Session();
        clearHighlights();
        setupChessboard();
    }

    @FXML
    public void handleUndo(ActionEvent e) {
        if (session.undo()) {
            board = session.getCurrentBoard();
            clearHighlights();
            setupChessboard();
        }
    }

    @FXML
    public void handleExit(ActionEvent e) {
        Main.switchScene("/ui/resources/welcome.fxml", "中国象棋 - 欢迎");
    }
}