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
import java.util.UUID;

public class ChessboardController {

    @FXML private GridPane chessboardGrid;

    private Session session;
    private PieceOnBoard selectedPiece;
    private int selectedRow = -1;
    private int selectedCol = -1;
    private List<ImageView> highlightViews = new ArrayList<>();

    @FXML
    public void initialize() {
        session = new Session(UUID.randomUUID(), UUID.randomUUID(), Board.INITIAL_CODE, false, 0);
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

        Board board = session.getBoard();
        for (int row = 0; row < Board.HEIGHT; row++) {
            for (int col = 0; col < Board.WIDTH; col++) {
                PieceOnBoard pob = board.at(col, row);
                if (pob != null) {
                    ImageView pieceView = createPieceView(pob);
                    chessboardGrid.add(pieceView, col, row);
                    addPieceClickListener(pieceView, pob, row, col);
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

    private ImageView createPieceView(PieceOnBoard pob) {
        ResID resId = getPieceResId(pob);
        ImageView view = new ImageView(ResourcesManager.getInstance().get_image(resId));
        view.setFitWidth(50);
        view.setFitHeight(50);
        return view;
    }

    private ResID getPieceResId(PieceOnBoard pob) {
        String className = pob.getPieceTypeName ();
        if (pob.getSide() == Side.RED) {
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

    private void addPieceClickListener(ImageView view, PieceOnBoard pob, int row, int col) {
        view.setOnMouseClicked(e -> {
            if (pob.getSide() == session.getCurrentSide()) {
                selectPiece(pob, row, col);
            }
            e.consume();
        });
    }

    private void selectPiece(PieceOnBoard pob, int row, int col) {
        clearHighlights();
        selectedPiece = pob;
        selectedRow = row;
        selectedCol = col;

        ImageView selectFrame = createHighlight(ResID.selected_frame);
        chessboardGrid.add(selectFrame, col, row);
        highlightViews.add(selectFrame);

        showPossibleMoves(pob);
    }

    private void showPossibleMoves(PieceOnBoard pob) {
        var moves = pob.legalMoves();
        // TODO: 现在每个MoveOnBoard都包含boardCode和verdict。
        // 应该根据verdict的不同（如走完这一步会继续对局/将军/将死/困毙/送将）改变格子颜色，
        // 同时点击这些禁手棋的格子会类似弹窗警告。

        // for (var m : moves) {
        //     ImageView moveFrame = createHighlight(ResID.reachable_frame);
        //     chessboardGrid.add(moveFrame, m.to.getX(), m.to.getY());
        //     highlightViews.add(moveFrame);
        // }
    }

    private ImageView createHighlight(ResID resId) {
        ImageView view = new ImageView(ResourcesManager.getInstance().get_image(resId));
        view.setFitWidth(50);
        view.setFitHeight(50);
        return view;
    }

    private void handleCellClick(int row, int col) {
        if (selectedPiece == null) return;

        // TODO: 重写。session.move() 只能传入合法的 MoveOnBoard
        // 也就是boardCode相符的，并返回 MoveOnBoardNotated。
        // 这些MoveOnBoard应该是从showPossibleMoves里获取的。

        // Location dest = new Location(col, row);
        // PieceOnBoard targetPiece = session.getBoard().at(dest);
        // if (targetPiece != null && targetPiece.getSide() == selectedPiece.getSide()) {
        //     selectPiece(targetPiece, row, col);
        //     return;
        // }

        // Object result = session.move(selectedPiece, dest);

        // if (result instanceof Move) {
        //     clearHighlights();
        //     setupChessboard();
        //     checkGameOver();
        // }
    }

    private void clearHighlights() {
        chessboardGrid.getChildren().removeAll(highlightViews);
        highlightViews.clear();
        selectedPiece = null;
    }

    private void checkGameOver() {
        // boolean redAlive = false, blackAlive = false;
        // for (int row = 0; row < Board.HEIGHT; row++) {
        //     for (int col = 0; col < Board.WIDTH; col++) {
        //         PieceOnBoard pob = session.getBoard().at(col, row);
        //         if (pob != null && pob.getPieceTypeName ().equals("General")) {
        //             if (pob.getSide() == Side.RED) redAlive = true;
        //             else blackAlive = true;
        //         }
        //     }
        // }

        // if (!redAlive) showAlert("游戏结束", "黑方胜利！红方帅被吃掉");
        // else if (!blackAlive) showAlert("游戏结束", "红方胜利！黑方将被吃掉");
    }

    private void showAlert(String title, String msg) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setContentText(msg);
        alert.showAndWait();
    }


    @FXML
    public void handleRestart(ActionEvent e) {
        session = new Session(UUID.randomUUID(), UUID.randomUUID(), Board.INITIAL_CODE, false, 0);
        clearHighlights();
        setupChessboard();
    }

    @FXML
    public void handleUndo(ActionEvent e) {
        // if (session.undo()) {
        //     clearHighlights();
        //     setupChessboard();
        // }
    }

    @FXML
    public void handleExit(ActionEvent e) {
        Main.switchScene("/ui/resources/welcome.fxml", "中国象棋 - 欢迎");
    }
}