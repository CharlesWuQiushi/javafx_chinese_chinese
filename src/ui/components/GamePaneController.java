package ui.components;

import core.Board;
import core.FENCode;
import core.PieceOnSide;
import javafx.fxml.FXML;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.*;
import javafx.scene.layout.RowConstraints;
import javafx.geometry.Pos;
import javafx.scene.shape.Rectangle;
import ui.ResourcesManager;

/**
 * Lobby 左侧“棋局面板”：棋盘预览 + 操作条 + 历史/计时占位。
 *
 * 说明：为了最大化复用既有棋盘渲染/走子逻辑，本组件目前采用“预览模式”策略：
 * - 仅展示棋盘背景 + FEN 文本与解析状态。
 * - 真正可走子/对局中交互仍由 Chessboard 场景负责（Main.switchTo(CHESSBOARD)）。
 *
 * 后续可扩展方向：把 ChessboardController 的棋盘渲染抽成可嵌入节点，再升级本面板为可走子。
 */
public class GamePaneController {

    public enum Mode {
        PREVIEW,
        VIEW_ONLY,
        INTERACTIVE
    }

    @FXML private BorderPane root;

    // 中间：棋盘背景（预览）
    @FXML private StackPane boardCanvas;
    @FXML private ImageView boardBackground;

    // 下方：操作按钮
    @FXML private Button btnStartOrContinue;
    @FXML private Button btnUndo;
    @FXML private Button btnDraw;
    @FXML private Button btnResign;

    // 右侧：玩家信息 + 历史/计时
    @FXML private Label redPlayerLabel;
    @FXML private Label blackPlayerLabel;
    @FXML private Label modeLabel;
    @FXML private Label sessionLabel;
    @FXML private Label fenStatusLabel;
    @FXML private TextArea fenTextArea;
    @FXML private ListView<String> historyList;
    @FXML private Label redClock;
    @FXML private Label blackClock;

    private Mode mode = Mode.PREVIEW;
    private String sessionId;

    // 棋盘预览：叠加在背景上的棋子层
    private GridPane pieceLayer;
    // 让棋子层严格跟随背景图的“可见区域”（避免按容器算导致拉伸/留白时偏移）
    private static final int BOARD_WIDTH = 600;
    private static final int BOARD_HEIGHT = 700;
    
    private Rectangle pieceLayerClip;

    @FXML
    private void initialize() {
        try {
            Image boardImage = ResourcesManager.CHESSBOARD_BG;
            boardBackground.setImage(boardImage);
            boardBackground.setPreserveRatio(false);
            boardBackground.setFitWidth(BOARD_WIDTH);
            boardBackground.setFitHeight(BOARD_HEIGHT);
        } catch (Exception e) {
            // ignore - preview only
        }

        ensurePieceLayer();

        setMode(Mode.PREVIEW);
        setFen(Board.INITIAL_CODE.toString());
    }

    private void ensurePieceLayer() {
        if (boardCanvas == null) return;
        if (pieceLayer != null) return;

        pieceLayer = new GridPane();
        pieceLayer.setMouseTransparent(true);
        pieceLayer.setPickOnBounds(false);
        pieceLayer.setAlignment(Pos.CENTER);

        // 固定尺寸
        pieceLayer.setPrefSize(BOARD_WIDTH, BOARD_HEIGHT);
        pieceLayer.setMinSize(BOARD_WIDTH, BOARD_HEIGHT);
        pieceLayer.setMaxSize(BOARD_WIDTH, BOARD_HEIGHT);

        pieceLayerClip = new Rectangle(BOARD_WIDTH, BOARD_HEIGHT);
        pieceLayer.setClip(pieceLayerClip);

        // 10 行 x 9 列
        for (int c = 0; c < Board.WIDTH; c++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 / Board.WIDTH);
            cc.setFillWidth(true);
            pieceLayer.getColumnConstraints().add(cc);
        }
        for (int r = 0; r < Board.HEIGHT; r++) {
            RowConstraints rc = new RowConstraints();
            rc.setPercentHeight(100.0 / Board.HEIGHT);
            rc.setFillHeight(true);
            pieceLayer.getRowConstraints().add(rc);
        }

        // 叠在背景图之上
        boardCanvas.getChildren().add(pieceLayer);
    }

    public Mode getMode() {
        return mode;
    }

    public String getSessionId() {
        return sessionId;
    }

    public BorderPane getRoot() {
        return root;
    }

    public void setMode(Mode mode) {
        this.mode = mode;
        if (modeLabel != null) {
            modeLabel.setText(switch (mode) {
                case PREVIEW -> "预览";
                case VIEW_ONLY -> "仅查看";
                case INTERACTIVE -> "可操作";
            });
        }

        boolean interactive = mode == Mode.INTERACTIVE;
        if (btnUndo != null) btnUndo.setDisable(!interactive);
        if (btnDraw != null) btnDraw.setDisable(!interactive);
        if (btnResign != null) btnResign.setDisable(!interactive);
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
        if (sessionLabel != null) {
            sessionLabel.setText(sessionId == null ? "" : ("Session: " + sessionId));
        }
    }

    /**
     * 设置红方玩家名称
     */
    public void setRedPlayerName(String name) {
        if (redPlayerLabel != null) {
            redPlayerLabel.setText(name == null || name.isEmpty() ? "--" : name);
        }
    }

    /**
     * 设置黑方玩家名称
     */
    public void setBlackPlayerName(String name) {
        if (blackPlayerLabel != null) {
            blackPlayerLabel.setText(name == null || name.isEmpty() ? "--" : name);
        }
    }

    /**
     * 设置预览局面（FEN）。当前仅校验并展示。
     */
    public void setFen(String fen) {
        if (fenTextArea != null) fenTextArea.setText(fen == null ? "" : fen);

        ensurePieceLayer();

        if (fen == null || fen.isBlank()) {
            if (fenStatusLabel != null) fenStatusLabel.setText("FEN: (空)");
            clearPieceLayer();
            return;
        }

        try {
            // 先用 FENCode 自带校验；再手动解析棋子摆放部分
            new FENCode(fen);
            renderFenToPieceLayer(fen);
            if (fenStatusLabel != null) fenStatusLabel.setText("FEN: OK");
        } catch (Exception e) {
            clearPieceLayer();
            if (fenStatusLabel != null) fenStatusLabel.setText("FEN: 无法解析");
        }
    }

    private void clearPieceLayer() {
        if (pieceLayer != null) pieceLayer.getChildren().clear();
    }

    /**
     * 将 FEN 渲染为棋子图片（只读预览）。
     * 说明：仅使用 FEN 的棋盘部分（前 10 行），忽略 side/halfMove 等信息。
     */
    private void renderFenToPieceLayer(String fen) {
        if (pieceLayer == null) return;
        pieceLayer.getChildren().clear();

        String boardPart = fen.trim().split("\\s+", 2)[0];
        String[] rows = boardPart.split("/");
        if (rows.length != Board.HEIGHT) throw new IllegalArgumentException("Invalid FEN rows");

        double cellWidth = (double) BOARD_WIDTH / Board.WIDTH;
        double cellHeight = (double) BOARD_HEIGHT / Board.HEIGHT;
        double pieceSize = Math.min(cellWidth, cellHeight) * 0.7;
        
        for (int y = 0; y < Board.HEIGHT; y++) {
            int x = 0;
            for (char c : rows[y].toCharArray()) {
                if (Character.isDigit(c)) {
                    x += (c - '0');
                    continue;
                }
                if (!Character.isLetter(c)) throw new IllegalArgumentException("Invalid piece char");

                PieceOnSide pos = FENCode.decodePiece(c);
                if (pos != null) {
                    Image img = ResourcesManager.getImage(pos);
                    if (img != null) {
                        ImageView iv = new ImageView(img);
                        iv.setPreserveRatio(true);
                        iv.setFitWidth(pieceSize);
                        iv.setFitHeight(pieceSize);
                        // 添加阴影效果
                        iv.setEffect(new javafx.scene.effect.DropShadow(12, 3, 4, javafx.scene.paint.Color.rgb(0, 0, 0, 0.5)));
                        pieceLayer.add(iv, x, y);
                        GridPane.setHalignment(iv, javafx.geometry.HPos.CENTER);
                        GridPane.setValignment(iv, javafx.geometry.VPos.CENTER);
                    }
                }
                x++;
            }
            if (x != Board.WIDTH) throw new IllegalArgumentException("Invalid row width");
        }
    }

    public String getFen() {
        return fenTextArea != null ? fenTextArea.getText() : null;
    }

    public void setPrimaryButtonText(String text) {
        if (btnStartOrContinue != null) btnStartOrContinue.setText(text);
    }

    public void setOnPrimaryAction(Runnable r) {
        if (btnStartOrContinue != null) {
            btnStartOrContinue.setOnAction(e -> { if (r != null) r.run(); });
        }
    }

    public void setOnFenChanged(Runnable r) {
        if (fenTextArea != null) {
            fenTextArea.textProperty().addListener((o, oldV, newV) -> {
                if (r != null) r.run();
            });
        }
    }

    /**
     * 清空历史记录列表
     */
    public void clearHistory() {
        if (historyList != null) {
            historyList.getItems().clear();
        }
    }

    /**
     * 设置历史记录列表（用于历史对局回放）
     */
    public void setHistoryMoves(java.util.List<String> moves) {
        if (historyList == null) return;
        historyList.getItems().clear();
        if (moves != null) {
            historyList.getItems().addAll(moves);
        }
    }

    /**
     * 设置历史记录列表选择回调（用于回放时跳转到指定步骤）
     */
    public void setOnHistorySelected(java.util.function.Consumer<Integer> callback) {
        if (historyList == null) return;
        historyList.getSelectionModel().selectedIndexProperty().addListener((o, oldV, newV) -> {
            if (callback != null && newV != null && newV.intValue() >= 0) {
                callback.accept(newV.intValue());
            }
        });
    }
}
