package ui;

import client.HttpsClient;
import client.ServerConfig;
import client.TcpClient;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GameLobbyController implements Initializable {

    @FXML private ToggleButton btnViewLobby;
    @FXML private ToggleButton btnViewHistory;
    @FXML private VBox viewLobby;
    @FXML private VBox viewHistory;
    
    @FXML private VBox onlineUserList;  // 实际上是"未完成对局列表"
    @FXML private VBox historyList;
    @FXML private VBox lobbyEmptyState;
    @FXML private VBox historyEmptyState;
    
    @FXML private TextField lobbySearchField;
    @FXML private TextField historySearchUser;
    @FXML private DatePicker historySearchDate;
    @FXML private Label paginationLabel;

    private final ToggleGroup viewToggleGroup = new ToggleGroup();
    private final ExecutorService executor = Executors.newFixedThreadPool(2);

    // 分页状态
    private int historyCurrentPage = 0;
    private static final int PAGE_SIZE = 20;
    private int historyTotal = 0;

    // 缓存 ReconnectState（从 TCP 连接获取）
    private TcpClient.ReconnectState cachedReconnectState;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupToggleGroup();
        setupSearchDebounce();
        
        // 加载未完成对局（从 TCP 连接状态获取）
        loadPendingSessions();
        
        // 加载历史对局（从 HTTPS API 获取）
        loadHistorySessions();
        
        System.out.println("GameLobbyController 初始化完成");
    }

    private void setupToggleGroup() {
        if (btnViewLobby != null) btnViewLobby.setToggleGroup(viewToggleGroup);
        if (btnViewHistory != null) btnViewHistory.setToggleGroup(viewToggleGroup);
        viewToggleGroup.selectedToggleProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal == null && oldVal != null) oldVal.setSelected(true);
        });
    }

    @FXML
    private void onViewToggle() {
        boolean isLobby = btnViewLobby != null && btnViewLobby.isSelected();
        if (viewLobby != null) {
            viewLobby.setVisible(isLobby);
            viewLobby.setManaged(isLobby);
        }
        if (viewHistory != null) {
            viewHistory.setVisible(!isLobby);
            viewHistory.setManaged(!isLobby);
        }
        
        // 切换到历史标签时刷新
        if (!isLobby) {
            loadHistorySessions();
        }
    }

    private void setupSearchDebounce() {
        PauseTransition pause = new PauseTransition(Duration.millis(300));
        pause.setOnFinished(e -> filterLists());
        
        if (lobbySearchField != null) {
            lobbySearchField.textProperty().addListener((o, old, newVal) -> pause.playFromStart());
        }
        if (historySearchUser != null) {
            historySearchUser.textProperty().addListener((o, old, newVal) -> pause.playFromStart());
        }
    }

    private void filterLists() {
        if (btnViewHistory != null && btnViewHistory.isSelected()) {
            historyCurrentPage = 0;
            loadHistorySessions();
        }
    }

    @FXML
    private void handleHistorySearch() {
        historyCurrentPage = 0;
        loadHistorySessions();
    }

    // ==================== 未完成对局加载 ====================

    /**
     * 加载未完成的对局（包括进行中的对局和待接受的邀请）
     * 数据来源：TCP 连接的 ReconnectState
     */
    private void loadPendingSessions() {
        if (onlineUserList == null) return;
        
        // 从 ClientEventListener 获取缓存的状态
        ClientEventListener listener = ClientEventListener.getInstance();
        this.cachedReconnectState = listener.getCachedReconnectState();
        
        displayPendingSessions();
    }

    /**
     * 显示未完成的对局列表
     */
    private void displayPendingSessions() {
        if (onlineUserList == null) return;
        
        onlineUserList.getChildren().clear();
        
        if (cachedReconnectState == null) {
            // 没有缓存的状态，显示空提示
            updateEmptyState(onlineUserList, lobbyEmptyState);
            return;
        }
        
        // 1. 显示进行中的对局
        if (cachedReconnectState.hasOngoingSession() && cachedReconnectState.ongoingSession() != null) {
            TcpClient.OngoingSession ongoing = cachedReconnectState.ongoingSession();
            HBox item = createOngoingSessionItem(ongoing);
            onlineUserList.getChildren().add(item);
        }
        
        // 2. 显示待处理的邀请
        if (cachedReconnectState.pendingSessions() != null) {
            for (TcpClient.PendingSessionInfo pending : cachedReconnectState.pendingSessions()) {
                HBox item = createPendingSessionItem(pending);
                onlineUserList.getChildren().add(item);
            }
        }
        
        updateEmptyState(onlineUserList, lobbyEmptyState);
    }

    /**
     * 缓存 ReconnectState（由 ClientEventListener 调用）
     */
    public void updateReconnectState(TcpClient.ReconnectState state) {
        this.cachedReconnectState = state;
        Platform.runLater(this::displayPendingSessions);
    }

    // ==================== 历史对局加载 ====================

    private void loadHistorySessions() {
        String opponentFilter = historySearchUser != null ? historySearchUser.getText().trim() : "";
        if (opponentFilter.isEmpty()) opponentFilter = null;
        
        final String opponent = opponentFilter;
        final int start = historyCurrentPage * PAGE_SIZE;
        final int end = start + PAGE_SIZE - 1;
        
        Task<HttpsClient.SessionsResult> task = new Task<>() {
            @Override
            protected HttpsClient.SessionsResult call() {
                HttpsClient client = new HttpsClient(
                    ServerConfig.getHost(), 
                    ServerConfig.getHttpsPort()
                );
                return client.getSessions(opponent, start, end);
            }
        };

        task.setOnSucceeded(e -> {
            HttpsClient.SessionsResult result = task.getValue();
            Platform.runLater(() -> {
                if (result instanceof HttpsClient.SessionsResult.Success success) {
                    historyTotal = success.total();
                    displayHistorySessions(success.sessions());
                    updatePaginationLabel();
                } else if (result instanceof HttpsClient.SessionsResult.Failure failure) {
                    ModernDialog.showError(Main.getPrimaryStage(), "加载失败", failure.error());
                }
            });
        });

        task.setOnFailed(e -> {
            Platform.runLater(() -> {
                Throwable ex = task.getException();
                ModernDialog.showError(Main.getPrimaryStage(), "加载失败", 
                    ex != null ? ex.getMessage() : "未知错误");
            });
        });

        executor.submit(task);
    }

    private void displayHistorySessions(List<HttpsClient.SessionSummary> sessions) {
        if (historyList == null) return;
        
        historyList.getChildren().clear();
        
        for (HttpsClient.SessionSummary session : sessions) {
            historyList.getChildren().add(createHistoryItemReal(session));
        }
        
        updateEmptyState(historyList, historyEmptyState);
    }

    private void updateEmptyState(VBox list, VBox emptyState) {
        if (list == null || emptyState == null) return;
        boolean isEmpty = list.getChildren().isEmpty();
        emptyState.setVisible(isEmpty);
        emptyState.setManaged(isEmpty);
    }

    private void updatePaginationLabel() {
        if (paginationLabel == null) return;
        int start = historyCurrentPage * PAGE_SIZE + 1;
        int end = Math.min((historyCurrentPage + 1) * PAGE_SIZE, historyTotal);
        if (historyTotal == 0) {
            paginationLabel.setText("暂无记录");
        } else {
            paginationLabel.setText("显示 " + start + "-" + end + " / " + historyTotal + " 项目");
        }
    }

    // ==================== 分页按钮 ====================

    @FXML
    private void onPageFirst() {
        if (historyCurrentPage > 0) {
            historyCurrentPage = 0;
            loadHistorySessions();
        }
    }

    @FXML
    private void onPagePrev() {
        if (historyCurrentPage > 0) {
            historyCurrentPage--;
            loadHistorySessions();
        }
    }

    @FXML
    private void onPageNext() {
        int maxPage = (historyTotal - 1) / PAGE_SIZE;
        if (historyCurrentPage < maxPage) {
            historyCurrentPage++;
            loadHistorySessions();
        }
    }

    @FXML
    private void onPageLast() {
        int maxPage = (historyTotal - 1) / PAGE_SIZE;
        if (historyCurrentPage < maxPage) {
            historyCurrentPage = maxPage;
            loadHistorySessions();
        }
    }

    // ==================== 组件创建 ====================

    /**
     * 创建进行中对局的列表项
     */
    private HBox createOngoingSessionItem(TcpClient.OngoingSession session) {
        HBox item = new HBox(15);
        item.getStyleClass().add("list-item");
        item.setAlignment(Pos.CENTER_LEFT);
        item.setStyle("-fx-background-color: #e8f5e9;"); // 绿色背景表示进行中

        Circle statusDot = new Circle(5);
        statusDot.setStyle("-fx-fill: #4caf50;"); // 绿色

        String opponentId = getOpponentId(session.redPlayerId(), session.blackPlayerId());
        Label nameLabel = new Label("对手: " + opponentId);
        nameLabel.getStyleClass().add("item-main");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label statusText = new Label("进行中 - " + session.currentSide() + "方走棋");
        statusText.getStyleClass().add("item-sub");
        statusText.setStyle("-fx-text-fill: #4caf50; -fx-font-weight: bold;");

        Button continueBtn = new Button("继续对局");
        continueBtn.getStyleClass().add("create-game-btn");
        continueBtn.setOnAction(e -> continueOngoingSession(session));

        item.getChildren().addAll(statusDot, nameLabel, spacer, statusText, continueBtn);
        return item;
    }

    /**
     * 创建待处理邀请的列表项
     */
    private HBox createPendingSessionItem(TcpClient.PendingSessionInfo pending) {
        HBox item = new HBox(15);
        item.getStyleClass().add("list-item");
        item.setAlignment(Pos.CENTER_LEFT);
        item.setStyle("-fx-background-color: #fff3e0;"); // 橙色背景表示待处理

        Circle statusDot = new Circle(5);
        statusDot.setStyle("-fx-fill: #ff9800;"); // 橙色

        String opponentName = pending.isCreator() ? pending.targetUsername() : pending.creatorUsername();
        Label nameLabel = new Label("对手: " + opponentName);
        nameLabel.getStyleClass().add("item-main");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        String statusStr;
        if (pending.isCreator()) {
            statusStr = pending.targetJoined() ? "等待对方准备" : "等待对方加入";
        } else {
            statusStr = "收到邀请";
        }
        Label statusText = new Label(statusStr);
        statusText.getStyleClass().add("item-sub");
        statusText.setStyle("-fx-text-fill: #ff9800;");

        if (!pending.isCreator() && !pending.targetJoined()) {
            // 收到邀请，可以接受
            Button acceptBtn = new Button("接受");
            acceptBtn.getStyleClass().add("create-game-btn");
            acceptBtn.setOnAction(e -> acceptInvite(pending.sessionId()));
            item.getChildren().addAll(statusDot, nameLabel, spacer, statusText, acceptBtn);
        } else if (pending.isCreator()) {
            // 我创建的，可以取消
            Button cancelBtn = new Button("取消");
            cancelBtn.setStyle("-fx-background-color: #e74c3c; -fx-text-fill: white;");
            cancelBtn.setOnAction(e -> cancelSession(pending.sessionId()));
            item.getChildren().addAll(statusDot, nameLabel, spacer, statusText, cancelBtn);
        } else {
            item.getChildren().addAll(statusDot, nameLabel, spacer, statusText);
        }
        
        return item;
    }

    private String getOpponentId(String redPlayerId, String blackPlayerId) {
        String myId = Main.getCurrentUser() != null ? Main.getCurrentUser().id().toString() : "";
        return myId.equals(redPlayerId) ? blackPlayerId : redPlayerId;
    }

    private void continueOngoingSession(TcpClient.OngoingSession session) {
        // 直接进入棋盘界面，使用 session 信息初始化
        // 这里可以创建一个 GameStartInfo 并传递
        Main.switchScene("/ui/resources/Chessboard.fxml", "中国象棋 - 继续对局");
    }

    private void acceptInvite(String sessionId) {
        TcpClient tcpClient = Main.getTcpClient();
        if (tcpClient != null) {
            tcpClient.joinSession(sessionId);
            ModernDialog.showInfo(Main.getPrimaryStage(), "已接受", "已接受邀请，等待对局开始...");
        }
    }

    private void cancelSession(String sessionId) {
        TcpClient tcpClient = Main.getTcpClient();
        if (tcpClient != null) {
            tcpClient.cancelSession(sessionId);
            // 刷新列表
            loadPendingSessions();
        }
    }

    private HBox createHistoryItemReal(HttpsClient.SessionSummary session) {
        HBox item = new HBox(15);
        item.getStyleClass().add("list-item");
        item.setAlignment(Pos.CENTER_LEFT);

        String shortId = session.sessionId().length() > 8 
            ? session.sessionId().substring(0, 8) 
            : session.sessionId();
        Label idLabel = new Label("#" + shortId);
        idLabel.getStyleClass().add("item-id");
        idLabel.setMinWidth(80);

        String currentUserId = Main.getCurrentUser() != null 
            ? Main.getCurrentUser().id().toString() 
            : "";
        String opponentId = currentUserId.equals(session.redPlayerId()) 
            ? session.blackPlayerId() 
            : session.redPlayerId();
        Label oppLabel = new Label("对手: " + opponentId);
        oppLabel.getStyleClass().add("item-main");

        Label resLabel = new Label();
        switch (session.status()) {
            case "FINISHED" -> {
                resLabel.setText("已结束");
                resLabel.getStyleClass().add("result-draw");
            }
            case "RED_WIN" -> {
                boolean iWon = currentUserId.equals(session.redPlayerId());
                resLabel.setText(iWon ? "你获胜" : "失败");
                resLabel.getStyleClass().add(iWon ? "result-win" : "result-loss");
            }
            case "BLACK_WIN" -> {
                boolean iWon = currentUserId.equals(session.blackPlayerId());
                resLabel.setText(iWon ? "你获胜" : "失败");
                resLabel.getStyleClass().add(iWon ? "result-win" : "result-loss");
            }
            case "DRAW" -> {
                resLabel.setText("和棋");
                resLabel.getStyleClass().add("result-draw");
            }
            default -> {
                resLabel.setText(session.status());
                resLabel.getStyleClass().add("result-draw");
            }
        }

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label dateLabel = new Label("时间: " + session.createdAt());
        dateLabel.getStyleClass().add("item-sub");

        item.getChildren().addAll(idLabel, oppLabel, resLabel, spacer, dateLabel);
        item.setOnMouseClicked(e -> openHistoryReplay(session.sessionId()));

        return item;
    }

    private void openHistoryReplay(String sessionId) {
        boolean confirm = ModernDialog.showConfirm(Main.getPrimaryStage(), 
            "查看历史棋局", "确定要查看这局棋的回放吗？");
        
        if (!confirm) return;

        Task<HttpsClient.SessionDetailResult> task = new Task<>() {
            @Override
            protected HttpsClient.SessionDetailResult call() {
                HttpsClient client = new HttpsClient(
                    ServerConfig.getHost(), 
                    ServerConfig.getHttpsPort()
                );
                return client.getSessionDetail(sessionId);
            }
        };

        task.setOnSucceeded(e -> {
            HttpsClient.SessionDetailResult result = task.getValue();
            Platform.runLater(() -> {
                if (result instanceof HttpsClient.SessionDetailResult.Success success) {
                    openChessboardInReplayMode(success.session(), success.actions());
                } else if (result instanceof HttpsClient.SessionDetailResult.Failure failure) {
                    ModernDialog.showError(Main.getPrimaryStage(), "加载失败", failure.error());
                }
            });
        });

        task.setOnFailed(e -> {
            Platform.runLater(() -> {
                Throwable ex = task.getException();
                ModernDialog.showError(Main.getPrimaryStage(), "加载失败", 
                    ex != null ? ex.getMessage() : "未知错误");
            });
        });

        executor.submit(task);
    }

    private void openChessboardInReplayMode(HttpsClient.SessionSummary session, 
                                            List<HttpsClient.ActionRecord> actions) {
        ChessboardController.setReplayMode(session, actions);
        Main.switchScene("/ui/resources/Chessboard.fxml", "历史回放 - 只读模式");
    }

    // ==================== 创建对局 ====================

    @FXML
    private void handleCreateGame() {
        showCreateGameDialog(null);
    }

    private void showCreateGameDialog(String targetUser) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("创建棋局");
        dialog.initOwner(Main.getPrimaryStage());
        
        GridPane grid = new GridPane();
        grid.setHgap(20);
        grid.setVgap(10);
        grid.setPadding(new Insets(20));

        VBox configBox = new VBox(10);
        Label lblSide = new Label("选择持方:");
        ToggleGroup sideGroup = new ToggleGroup();
        RadioButton rbRed = new RadioButton("红方 (先手)");
        RadioButton rbBlack = new RadioButton("黑方 (后手)");
        rbRed.setToggleGroup(sideGroup); 
        rbRed.setSelected(true);
        rbBlack.setToggleGroup(sideGroup);

        Label lblTime = new Label("计时设置:");
        ComboBox<String> cbTime = new ComboBox<>();
        cbTime.getItems().addAll("无计时", "3分钟", "5分钟", "10分钟");
        cbTime.getSelectionModel().selectFirst();

        configBox.getChildren().addAll(lblSide, rbRed, rbBlack, new Separator(), lblTime, cbTime);

        VBox userBox = new VBox(10);
        Label lblUser = new Label("对手用户名:");
        TextField tfTarget = new TextField(targetUser == null ? "" : targetUser);
        tfTarget.setPromptText("输入对手用户名");
        tfTarget.setEditable(targetUser == null);
        
        Label hint = new Label("(服务器暂不支持查询在线用户列表，\n请直接输入对手用户名)");
        hint.setStyle("-fx-text-fill: #999; -fx-font-size: 11px;");
        
        userBox.getChildren().addAll(lblUser, tfTarget, hint);

        grid.add(configBox, 0, 0);
        grid.add(new Separator(javafx.geometry.Orientation.VERTICAL), 1, 0);
        grid.add(userBox, 2, 0);

        dialog.getDialogPane().setContent(grid);
        
        ButtonType btnCreate = new ButtonType("发送邀请", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, btnCreate);

        URL cssUrl = getClass().getResource("/ui/resources/GameLobby.css");
        if (cssUrl != null) {
            dialog.getDialogPane().getStylesheets().add(cssUrl.toExternalForm());
        }

        dialog.showAndWait().ifPresent(type -> {
            if (type == btnCreate) {
                String target = tfTarget.getText().trim();
                if (target.isEmpty()) {
                    ModernDialog.showError(Main.getPrimaryStage(), "错误", "请输入对手用户名");
                    return;
                }

                boolean isRed = rbRed.isSelected();
                boolean isTimed = !cbTime.getValue().equals("无计时");
                int duration = switch (cbTime.getValue()) {
                    case "3分钟" -> 180;
                    case "5分钟" -> 300;
                    case "10分钟" -> 600;
                    default -> 0;
                };

                TcpClient tcpClient = Main.getTcpClient();
                if (tcpClient != null) {
                    tcpClient.createSession(target, isRed, null, isTimed, duration);
                    ModernDialog.showInfo(Main.getPrimaryStage(), "邀请已发送", 
                        "已向 " + target + " 发送对局邀请，等待对方确认...");
                    // 刷新列表
                    loadPendingSessions();
                } else {
                    ModernDialog.showError(Main.getPrimaryStage(), "连接错误", 
                        "未连接到游戏服务器，请重新登录");
                }
            }
        });
    }
}