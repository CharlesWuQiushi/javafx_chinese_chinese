package ui.components;

import core.*;
import javafx.application.Platform;
import javafx.beans.property.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import session.Session;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * 统一的棋盘面板组件，支持多种显示模式。
 * 
 * 包含：状态栏、棋盘、操作按钮、玩家信息面板、历史走步列表。
 * 可用于对局页面和大厅预览。
 */
public class ChessBoardPanel extends HBox {

    // ==================== 显示模式 ====================

    public enum DisplayMode {
        /** 预览模式：仅显示棋盘和玩家名，隐藏操作按钮 */
        PREVIEW,
        /** 回放模式：显示上一步/下一步导航按钮，不可走棋 */
        REPLAY,
        /** 对局模式：显示悔棋/求和/认输按钮，可走棋 */
        INTERACTIVE
    }

    // ==================== 核心组件 ====================

    private final GamePane gamePane;
    private final AspectRatioPane boardWrapper;

    // 左侧区域
    private final VBox leftPane;
    private final Label statusBanner;
    private final StackPane boardContainer;
    private final HBox toolButtonsContainer;

    // 操作按钮 - 对局模式
    private final Button undoButton;
    private final Button drawButton;
    private final Button resignButton;

    // 操作按钮 - 回放模式
    private final Button prevButton;
    private final Button nextButton;

    // 主按钮（可自定义文本和行为）
    private final Button primaryButton;

    // 右侧区域
    private final VBox rightPane;
    private final VBox blackPlayerPanel;
    private final Label blackPlayerName;
    private final Label blackPlayerStatus;
    private final VBox redPlayerPanel;
    private final Label redPlayerName;
    private final Label redPlayerStatus;

    // 历史记录
    private final VBox historyContainer;
    private final Label historyTitle;
    private final HBox historyHeader;
    private final Label historyHeaderRoundHeader;
    private final Label historyHeaderLeftHeader;
    private final Label historyHeaderRightHeader;
    private final ScrollPane historyScrollPane;
    private final VBox historyRows;
    private final List<Button> moveButtonList = new ArrayList<>();

    // ==================== 状态 ====================

    private final ObjectProperty<DisplayMode> mode = new SimpleObjectProperty<>(DisplayMode.PREVIEW);
    private Session session;
    private Board board;
    private int currentViewingStep = -1;
    private UUID localPlayerID;

    // 历史 FEN 列表（用于回放）
    private final List<String> historyFenList = new ArrayList<>();

    // ==================== 回调 ====================

    private Consumer<MoveOnBoard> onMoveRequest;
    private Runnable onUndoRequest;
    private Runnable onDrawRequest;
    private Runnable onResignRequest;
    private Runnable onPrimaryAction;
    private Consumer<Integer> onHistoryStepSelected;

    // ==================== 构造函数 ====================

    public ChessBoardPanel() {
        getStyleClass().add("chess-board-panel");
        setSpacing(20);
        setPadding(new Insets(20));

        // ===== 左侧：棋盘 + 状态 + 按钮 =====
        leftPane = new VBox(15);
        leftPane.setAlignment(Pos.CENTER);
        HBox.setHgrow(leftPane, Priority.ALWAYS);

        // 状态横幅
        statusBanner = new Label("对局进行中");
        statusBanner.getStyleClass().addAll("status-banner", "title-2");

        // 棋盘容器
        boardContainer = new StackPane();
        boardContainer.getStyleClass().add("board-container");
        VBox.setVgrow(boardContainer, Priority.ALWAYS);

        gamePane = new GamePane();
        boardWrapper = new AspectRatioPane(0.9); // 9:10
        boardWrapper.getChildren().add(gamePane);
        boardContainer.getChildren().add(boardWrapper);

        gamePane.setOnMoveRequest(move -> {
            if (onMoveRequest != null)
                onMoveRequest.accept(move);
        });

        // 工具按钮容器
        toolButtonsContainer = new HBox(15);
        toolButtonsContainer.setAlignment(Pos.CENTER);
        toolButtonsContainer.getStyleClass().add("tool-buttons");

        // 对局模式按钮
        undoButton = new Button("悔棋");
        undoButton.getStyleClass().add("tool-button");
        undoButton.setOnAction(e -> {
            if (onUndoRequest != null)
                onUndoRequest.run();
        });

        drawButton = new Button("求和");
        drawButton.getStyleClass().add("tool-button");
        drawButton.setOnAction(e -> {
            if (onDrawRequest != null)
                onDrawRequest.run();
        });

        resignButton = new Button("认输");
        resignButton.getStyleClass().add("tool-button");
        resignButton.setOnAction(e -> {
            if (onResignRequest != null)
                onResignRequest.run();
        });

        // 回放模式按钮
        prevButton = new Button("◀ 上一步");
        prevButton.getStyleClass().add("tool-button");
        prevButton.setOnAction(e -> navigateHistory(-1));

        nextButton = new Button("下一步 ▶");
        nextButton.getStyleClass().add("tool-button");
        nextButton.setOnAction(e -> navigateHistory(1));

        // 主按钮
        primaryButton = new Button("返回大厅");
        primaryButton.getStyleClass().add("back-button");
        primaryButton.setOnAction(e -> {
            if (onPrimaryAction != null)
                onPrimaryAction.run();
        });

        leftPane.getChildren().addAll(statusBanner, boardContainer, toolButtonsContainer);

        // ===== 右侧：玩家面板 + 历史 =====
        rightPane = new VBox(15);
        rightPane.getStyleClass().add("right-panel");
        rightPane.setPrefWidth(320);
        rightPane.setMinWidth(320);
        rightPane.setMaxWidth(320);

        // 黑方玩家面板
        blackPlayerPanel = new VBox(8);
        blackPlayerPanel.getStyleClass().addAll("player-panel", "black-player-panel");
        blackPlayerPanel.setPadding(new Insets(15));

        Label blackSideLabel = new Label("黑方");
        blackSideLabel.getStyleClass().addAll("player-side-label", "black-side");
        blackPlayerName = new Label("等待玩家...");
        blackPlayerName.getStyleClass().addAll("player-name", "black-player-name");
        blackPlayerStatus = new Label("");
        blackPlayerStatus.getStyleClass().add("player-status");
        blackPlayerPanel.getChildren().addAll(blackSideLabel, blackPlayerName, blackPlayerStatus);

        // 历史容器
        historyContainer = new VBox(10);
        historyContainer.getStyleClass().add("history-container");
        VBox.setVgrow(historyContainer, Priority.ALWAYS);

        historyTitle = new Label("走棋历史");
        historyTitle.getStyleClass().add("history-title");

        historyHeader = new HBox();
        historyHeader.getStyleClass().add("history-header");
        historyHeader.setAlignment(Pos.CENTER);
        historyHeaderRoundHeader = new Label("回合");
        historyHeaderRoundHeader.setMinWidth(30);
        historyHeaderRoundHeader.getStyleClass().add("header-cell");
        historyHeaderLeftHeader = new Label("红方");
        historyHeaderLeftHeader.setMinWidth(80);
        historyHeaderLeftHeader.getStyleClass().add("header-cell");
        historyHeaderRightHeader = new Label("黑方");
        historyHeaderRightHeader.setMinWidth(80);
        historyHeaderRightHeader.getStyleClass().add("header-cell");
        historyHeader.getChildren().addAll(historyHeaderRoundHeader, historyHeaderLeftHeader, historyHeaderRightHeader);

        historyScrollPane = new ScrollPane();
        historyScrollPane.setFitToWidth(true);
        historyScrollPane.getStyleClass().add("history-scroll");
        VBox.setVgrow(historyScrollPane, Priority.ALWAYS);

        historyRows = new VBox(5);
        historyRows.getStyleClass().add("history-rows");
        historyScrollPane.setContent(historyRows);

        historyContainer.getChildren().addAll(historyTitle, historyHeader, historyScrollPane);

        // 红方玩家面板
        redPlayerPanel = new VBox(8);
        redPlayerPanel.getStyleClass().addAll("player-panel", "red-player-panel");
        redPlayerPanel.setPadding(new Insets(15));

        Label redSideLabel = new Label("红方");
        redSideLabel.getStyleClass().addAll("player-side-label", "red-side");
        redPlayerName = new Label("等待玩家...");
        redPlayerName.getStyleClass().addAll("player-name", "red-player-name");
        redPlayerStatus = new Label("");
        redPlayerStatus.getStyleClass().add("player-status");
        redPlayerPanel.getChildren().addAll(redSideLabel, redPlayerName, redPlayerStatus);

        rightPane.getChildren().addAll(blackPlayerPanel, historyContainer, redPlayerPanel);

        getChildren().addAll(leftPane, rightPane);

        // 初始化模式
        setMode(DisplayMode.PREVIEW);
    }

    // ==================== 模式切换 ====================

    public DisplayMode getMode() {
        return mode.get();
    }

    public ObjectProperty<DisplayMode> modeProperty() {
        return mode;
    }

    public void setMode(DisplayMode newMode) {
        this.mode.set(newMode);
        updateModeUI();
    }

    private void updateModeUI() {
        DisplayMode currentMode = mode.get();
        toolButtonsContainer.getChildren().clear();

        switch (currentMode) {
            case PREVIEW -> {
                // 预览模式：隐藏操作按钮，只显示主按钮
                toolButtonsContainer.getChildren().add(primaryButton);
                statusBanner.setText("棋局预览");
                gamePane.setInteractive(false);
            }
            case REPLAY -> {
                // 回放模式：显示上一步/下一步按钮
                toolButtonsContainer.getChildren().addAll(prevButton, nextButton, primaryButton);
                statusBanner.setText("历史回放");
                gamePane.setInteractive(false);
                updateNavigationButtons();
            }
            case INTERACTIVE -> {
                // 对局模式：显示悔棋/求和/认输按钮
                toolButtonsContainer.getChildren().addAll(undoButton, drawButton, resignButton, primaryButton);
                updateStatusBanner();
                updateInteractiveState();
            }
        }
    }

    // ==================== 棋盘操作 ====================

    public void setBoard(Board board) {
        this.board = board;
        gamePane.setBoard(board);
    }

    public void setFen(String fenCode) {
        if (fenCode == null || fenCode.isEmpty()) {
            setBoard(new Board(Board.INITIAL_CODE));
        } else {
            try {
                setBoard(new Board(new FENCode(fenCode)));
            } catch (Exception e) {
                setBoard(new Board(Board.INITIAL_CODE));
            }
        }
    }

    public void setSession(Session session) {
        this.session = session;
        if (session != null) {
            gamePane.setBoard(session.getBoard());
        }
    }

    public Session getSession() {
        return session;
    }

    public GamePane getGamePane() {
        return gamePane;
    }

    // ==================== 玩家信息 ====================

    public void setRedPlayerName(String name) {
        redPlayerName.setText(name != null && !name.isEmpty() ? name : "等待玩家...");
    }

    public void setBlackPlayerName(String name) {
        blackPlayerName.setText(name != null && !name.isEmpty() ? name : "等待玩家...");
    }

    public void setRedPlayerStatus(String status) {
        redPlayerStatus.setText(status != null ? status : "");
    }

    public void setBlackPlayerStatus(String status) {
        blackPlayerStatus.setText(status != null ? status : "");
    }

    public void setLocalPlayerID(UUID id) {
        this.localPlayerID = id;
    }

    public void highlightCurrentPlayer(UUID redPlayerId, UUID blackPlayerId) {
        if (localPlayerID == null)
            return;

        boolean isRed = localPlayerID.equals(redPlayerId);
        boolean isBlack = localPlayerID.equals(blackPlayerId);

        redPlayerStatus.setText(isRed ? "（您）" : "");
        blackPlayerStatus.setText(isBlack ? "（您）" : "");

        redPlayerPanel.getStyleClass().remove("current-player");
        blackPlayerPanel.getStyleClass().remove("current-player");
        if (isRed)
            redPlayerPanel.getStyleClass().add("current-player");
        if (isBlack)
            blackPlayerPanel.getStyleClass().add("current-player");
    }

    // ==================== 状态更新 ====================

    public void updateStatusBanner() {
        if (session == null && board == null) {
            statusBanner.setText("棋局预览");
            return;
        }

        Side currentSide = session != null ? session.getCurrentSide()
                : getSideToMoveFromBoard();
        String sideName = currentSide == Side.RED ? "红方" : "黑方";

        if (gamePane.isCheckmate(currentSide)) {
            statusBanner.setText(sideName + "被将死");
        } else if (gamePane.isStalemate(currentSide)) {
            statusBanner.setText(sideName + "被困毙");
        } else if (gamePane.isKingInCheck(currentSide)) {
            statusBanner.setText(sideName + "应将");
        } else if (gamePane.isKingInCheck(currentSide.opposite())) {
            statusBanner.setText((currentSide == Side.RED ? "黑方" : "红方") + "将军");
        } else {
            statusBanner.setText(sideName + "走棋");
        }
    }

    public void updateInteractiveState() {
        if (mode.get() != DisplayMode.INTERACTIVE) {
            gamePane.setInteractive(false);
            return;
        }

        if (session == null || localPlayerID == null) {
            gamePane.setInteractive(false);
            return;
        }

        boolean isMyTurn = session.getCurrentPlayerID().equals(localPlayerID);
        Side mySide = localPlayerID.equals(session.getRedPlayerID()) ? Side.RED : Side.BLACK;

        gamePane.setInteractive(isMyTurn, mySide);

        updateTurnHighlight();
        updateStatusBanner();
    }

    private void updateTurnHighlight() {
        if (session == null)
            return;

        boolean isRedTurn = session.getCurrentSide() == Side.RED;

        redPlayerPanel.getStyleClass().remove("active-turn");
        blackPlayerPanel.getStyleClass().remove("active-turn");

        if (isRedTurn) {
            redPlayerPanel.getStyleClass().add("active-turn");
        } else {
            blackPlayerPanel.getStyleClass().add("active-turn");
        }
    }

    // ==================== 历史记录 ====================

    public void refreshHistoryFromSession() {
        if (session == null)
            return;
        List<MoveOnBoardNotated> moves = session.getMovesHistory();
        refreshHistoryFromMoves(moves);
    }

    public void clearHistory() {
        historyRows.getChildren().clear();
        moveButtonList.clear();
        currentViewingStep = -1;
    }

    public void refreshHistoryFromMoves(List<MoveOnBoardNotated> moves) {
        // 从 session 获取 isRedFirst，如果没有 session 则默认红方先手
        boolean isRedFirst = session != null ? session.isRedFirst() : true;
        refreshHistoryFromMoves(moves, isRedFirst);
    }

    public void refreshHistoryFromMoves(List<MoveOnBoardNotated> moves, boolean isRedFirst) {
        historyRows.getChildren().clear();
        moveButtonList.clear();

        historyHeaderLeftHeader.setText(session == null || session.isRedFirst() ? "红方" : "黑方");
        historyHeaderRightHeader.setText(session == null || session.isRedFirst() ? "黑方" : "红方");
        
        if (moves == null || moves.isEmpty()) {
            currentViewingStep = -1;
            return;
        }

        for (int round = 0; round < (moves.size() + 1) / 2; round++) {
            HBox row = createHistoryRow(moves, round, isRedFirst);
            historyRows.getChildren().add(row);
        }

        currentViewingStep = moves.size() - 1;
        if (currentViewingStep >= 0) {
            updateMoveButtonSelection(currentViewingStep);
        }

        // 滚动到底部
        Platform.runLater(() -> historyScrollPane.setVvalue(1.0));

        updateTurnHighlight();
    }

    private HBox createHistoryRow(List<MoveOnBoardNotated> moves, int round, boolean isRedFirst) {
        HBox row = new HBox(5);
        row.getStyleClass().add("history-row");
        row.setAlignment(Pos.CENTER_LEFT);

        Label roundLabel = new Label((round + 1) + ".");
        roundLabel.getStyleClass().add("round-number");
        roundLabel.setMinWidth(30);
        row.getChildren().add(roundLabel);

        // 根据 isRedFirst 决定左右位置
        // 红方先手：左边是偶数索引（红），右边是奇数索引（黑）
        // 黑方先手：左边是偶数索引（黑），右边是奇数索引（红）
        int firstIndex = round * 2;
        if (firstIndex < moves.size()) {
            Button firstBtn = createMoveButton(moves.get(firstIndex), firstIndex, isRedFirst);
            row.getChildren().add(firstBtn);
            moveButtonList.add(firstBtn);
        }

        int secondIndex = round * 2 + 1;
        if (secondIndex < moves.size()) {
            Button secondBtn = createMoveButton(moves.get(secondIndex), secondIndex, !isRedFirst);
            row.getChildren().add(secondBtn);
            moveButtonList.add(secondBtn);
        }

        return row;
    }

    private Button createMoveButton(MoveOnBoardNotated move, int stepIndex, boolean isRed) {
        String text = move.getNotationChn();
        Button btn = new Button(text);
        btn.getStyleClass().addAll("move-button", isRed ? "red-move" : "black-move");
        btn.setMinWidth(100);
        btn.setMaxWidth(100);

        btn.setOnAction(e -> jumpToHistoryStep(stepIndex));

        return btn;
    }

    private void jumpToHistoryStep(int stepIndex) {
        // 在回放模式下，即使没有 session 也要支持跳转
        if (mode.get() == DisplayMode.REPLAY) {
            // 历史回放模式：通知外部控制器处理
            currentViewingStep = stepIndex;
            updateMoveButtonSelection(stepIndex);

            if (onHistoryStepSelected != null) {
                onHistoryStepSelected.accept(stepIndex);
            }
            return;
        }

        // 交互模式/预览模式：需要 session
        if (session == null)
            return;

        List<MoveOnBoardNotated> moves = session.getMovesHistory();
        if (stepIndex < 0 || stepIndex >= moves.size())
            return;

        currentViewingStep = stepIndex;

        // 获取对应步骤的棋盘状态
        List<FENCode> boardHistory = session.getBoardHistory();
        if (stepIndex + 1 < boardHistory.size()) {
            FENCode fen = boardHistory.get(stepIndex + 1);
            Board viewBoard = new Board(fen);
            gamePane.setBoard(viewBoard);
        }

        updateMoveButtonSelection(stepIndex);

        // 如果是最后一步，恢复交互状态
        if (stepIndex == moves.size() - 1 && mode.get() == DisplayMode.INTERACTIVE) {
            gamePane.setBoard(session.getBoard());
            updateInteractiveState();
        } else {
            gamePane.setInteractive(false);
        }

        if (onHistoryStepSelected != null) {
            onHistoryStepSelected.accept(stepIndex);
        }
    }

    private void updateMoveButtonSelection(int selectedIndex) {
        for (int i = 0; i < moveButtonList.size(); i++) {
            Button btn = moveButtonList.get(i);
            btn.getStyleClass().remove("selected");
            if (i == selectedIndex) {
                btn.getStyleClass().add("selected");
            }
        }
    }

    // ==================== 回放导航 ====================

    public void setHistoryFenList(List<String> fenList) {
        historyFenList.clear();
        if (fenList != null) {
            historyFenList.addAll(fenList);
        }
        currentViewingStep = fenList != null && !fenList.isEmpty() ? 0 : -1;
        updateNavigationButtons();
    }

    private void navigateHistory(int delta) {
        if (historyFenList.isEmpty())
            return;

        int newStep = currentViewingStep + delta;
        if (newStep < 0)
            newStep = 0;
        if (newStep >= historyFenList.size())
            newStep = historyFenList.size() - 1;

        if (newStep != currentViewingStep) {
            currentViewingStep = newStep;
            setFen(historyFenList.get(currentViewingStep));
            updateMoveButtonSelection(currentViewingStep > 0 ? currentViewingStep - 1 : -1);
            updateNavigationButtons();
        }
    }

    private void updateNavigationButtons() {
        prevButton.setDisable(currentViewingStep <= 0);
        nextButton.setDisable(historyFenList.isEmpty() || currentViewingStep >= historyFenList.size() - 1);
    }

    // ==================== 主按钮配置 ====================

    public void setPrimaryButtonText(String text) {
        primaryButton.setText(text);
    }

    public void setPrimaryButtonVisible(boolean visible) {
        primaryButton.setVisible(visible);
        primaryButton.setManaged(visible);
    }

    // ==================== 回调设置 ====================

    public void setOnMoveRequest(Consumer<MoveOnBoard> callback) {
        this.onMoveRequest = callback;
    }

    public void setOnUndoRequest(Runnable callback) {
        this.onUndoRequest = callback;
    }

    public void setOnDrawRequest(Runnable callback) {
        this.onDrawRequest = callback;
    }

    public void setOnResignRequest(Runnable callback) {
        this.onResignRequest = callback;
    }

    public void setOnPrimaryAction(Runnable callback) {
        this.onPrimaryAction = callback;
    }

    public void setOnHistoryStepSelected(Consumer<Integer> callback) {
        this.onHistoryStepSelected = callback;
    }

    // ==================== 显示/隐藏控制 ====================

    public void setRightPanelVisible(boolean visible) {
        rightPane.setVisible(visible);
        rightPane.setManaged(visible);
    }

    public void setStatusBannerVisible(boolean visible) {
        statusBanner.setVisible(visible);
        statusBanner.setManaged(visible);
    }

    public void setToolButtonsVisible(boolean visible) {
        toolButtonsContainer.setVisible(visible);
        toolButtonsContainer.setManaged(visible);
    }

    // ==================== 辅助方法 ====================

    private Side getSideToMoveFromBoard() {
        if (board == null)
            return Side.RED;
        String fenStr = board.getFENCode().toString();
        String[] parts = fenStr.split(" ");
        if (parts.length > 1) {
            return parts[1].equalsIgnoreCase("b") ? Side.BLACK : Side.RED;
        }
        return Side.RED;
    }

    // ==================== 样式访问 ====================

    public Label getStatusBanner() {
        return statusBanner;
    }

    public VBox getRedPlayerPanel() {
        return redPlayerPanel;
    }

    public VBox getBlackPlayerPanel() {
        return blackPlayerPanel;
    }

    // ==================== 按钮控制 ====================

    public void disableAllButtons() {
        undoButton.setDisable(true);
        drawButton.setDisable(true);
        resignButton.setDisable(true);
    }

    public void enableAllButtons() {
        undoButton.setDisable(false);
        drawButton.setDisable(false);
        resignButton.setDisable(false);
    }
}
