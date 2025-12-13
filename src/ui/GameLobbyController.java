package ui;

import client.HttpsClient;
import client.TcpClient;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import ui.components.GamePaneController;
import ui.components.LobbySessionCardModel;
import ui.components.NewGameDialogController;
import ui.components.SessionCardController;

import java.net.URL;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

/**
 * 全新大厅页控制器：
 * - 左侧：GamePane（棋盘预览 + 操作条 + 右侧历史/计时占位）
 * - 右侧：对局列表（历史/新对局）
 */
public class GameLobbyController implements Initializable {

    // ===== include 的子控制器 =====
    @FXML private GamePaneController gamePaneController;

    // ===== 右侧面板 =====
    @FXML private MenuButton userMenu;

    @FXML private ToggleButton tabHistory;
    @FXML private ToggleButton tabNewGame;

    @FXML private VBox historyTools;
    @FXML private VBox newGameTools;

    @FXML private TextField historySearchUser;
    @FXML private TextField inviteUsernameField;

    @FXML private VBox sessionCardList;
    @FXML private VBox emptyState;
    @FXML private Label emptyStateText;

    @FXML private HBox paginationBar;
    @FXML private Label paginationLabel;

    private final ToggleGroup tabGroup = new ToggleGroup();

    private TcpClient.ReconnectState cachedReconnectState;

    // 历史分页
    private int historyCurrentPage = 0;
    private static final int PAGE_SIZE = 20;
    private int historyTotal = 0;

    // 缓存待邀请用户名：等待 SessionCreated 后发送 invite
    private String pendingInviteTarget;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        ClientEventListener.getInstance().setGameLobbyController(this);

        if (userMenu != null) {
            userMenu.setText(Main.getCurrentUser() != null ? Main.getCurrentUser().username() : "未登录");
        }

        // tabs
        if (tabHistory != null) tabHistory.setToggleGroup(tabGroup);
        if (tabNewGame != null) tabNewGame.setToggleGroup(tabGroup);
        if (tabHistory != null) tabHistory.setSelected(true);
        reflectTab();

        tabGroup.selectedToggleProperty().addListener((o, oldV, newV) -> {
            reflectTab();
            if (isHistoryTab()) loadHistorySessions();
            else refreshNewGameListFromReconnectState();
        });

        if (historySearchUser != null) {
            historySearchUser.textProperty().addListener((o, oldV, newV) -> {
                historyCurrentPage = 0;
                if (isHistoryTab()) loadHistorySessions();
            });
        }

        // 左侧面板：默认预览
        if (gamePaneController != null) {
            gamePaneController.setMode(GamePaneController.Mode.PREVIEW);
            gamePaneController.setPrimaryButtonText("进入棋盘");
            gamePaneController.setOnPrimaryAction(() -> Main.switchTo(Main.AppScene.CHESSBOARD));
        }

        // 初始化数据
        cachedReconnectState = ClientEventListener.getInstance().getCachedReconnectState();
        loadHistorySessions();
    }

    private boolean isHistoryTab() {
        return tabHistory != null && tabHistory.isSelected();
    }

    @FXML
    private void onTabChanged() {
        // FXML 绑定保留
        reflectTab();
    }

    private void reflectTab() {
        boolean history = isHistoryTab();

        if (historyTools != null) {
            historyTools.setVisible(history);
            historyTools.setManaged(history);
        }
        if (newGameTools != null) {
            newGameTools.setVisible(!history);
            newGameTools.setManaged(!history);
        }
        if (paginationBar != null) {
            paginationBar.setVisible(history);
            paginationBar.setManaged(history);
        }

        // tab 视觉：无需 CSS
        if (tabHistory != null && tabNewGame != null) {
            tabHistory.setDisable(history);
            tabNewGame.setDisable(!history);
        }
    }

    // ===== 用户菜单 =====

    @FXML
    private void onLogout() {
        TcpClient tcp = Main.getTcpClient();
        if (tcp != null) {
            try {
                tcp.close();
            } catch (Exception ignored) {
            }
        }
        Main.setTcpClient(null);
        Main.setCurrentUser(null);
        Main.switchTo(Main.AppScene.WELCOME);
    }

    // ===== 历史对局 =====

    private void loadHistorySessions() {
        String opponent = historySearchUser != null ? historySearchUser.getText().trim() : null;
        if (opponent != null && opponent.isEmpty()) opponent = null;

        final int start = historyCurrentPage * PAGE_SIZE;
        final int end = start + PAGE_SIZE - 1;
        final String opponentFinal = opponent;

        Task<HttpsClient.SessionsResult> task = new Task<>() {
            @Override
            protected HttpsClient.SessionsResult call() {
                return Main.getHttpsClient().getSessions(opponentFinal, start, end);
            }
        };

        task.setOnSucceeded(e -> {
            HttpsClient.SessionsResult result = task.getValue();
            Platform.runLater(() -> {
                if (result instanceof HttpsClient.SessionsResult.Success s) {
                    historyTotal = readInt(s, "total");
                    renderHistoryCards(readList(s, "sessions", HttpsClient.SessionSummary.class));
                    updatePaginationLabel();
                } else if (result instanceof HttpsClient.SessionsResult.Failure f) {
                    ModernDialog.showError(Main.getPrimaryStage(), "加载失败", f.error());
                }
            });
        });
        task.setOnFailed(e -> Platform.runLater(() -> {
            Throwable ex = task.getException();
            ModernDialog.showError(Main.getPrimaryStage(), "加载失败", ex != null ? ex.getMessage() : "未知错误");
        }));

        new Thread(task, "history-loader").start();
    }

    private void renderHistoryCards(List<HttpsClient.SessionSummary> sessions) {
        if (sessionCardList == null) return;
        sessionCardList.getChildren().clear();

        List<LobbySessionCardModel> models = new ArrayList<>();
        for (HttpsClient.SessionSummary s : sessions) {
            String title = "对手: " + opponentOf(s);
            String sessionId = readString(s, "sessionId");
            String subtitle = "Session " + sessionId;
            String metaLeft = readStringOrEmpty(s, "status");
            String metaRight = readStringOrEmpty(s, "createdAt");
            models.add(new LobbySessionCardModel(
                LobbySessionCardModel.Kind.HISTORY,
                sessionId,
                title,
                subtitle,
                metaLeft,
                metaRight,
                readString(s, "fenCode"),
                false,
                0,
                0,
                "历史"
            ));
        }

        for (LobbySessionCardModel m : models) {
            sessionCardList.getChildren().add(createSessionCardNode(m));
        }

        showEmptyIfNeeded(models.isEmpty(), "暂无历史对局");
    }

    private static String opponentOf(HttpsClient.SessionSummary s) {
        var me = Main.getCurrentUser();
        String myId = me != null ? me.id().toString() : "";
        String redId = readString(s, "redPlayerId");
        String blackId = readString(s, "blackPlayerId");
        if (myId.equals(redId)) return blackId;
        if (myId.equals(blackId)) return redId;
        // 未登录或不在该对局中：退化为显示双方 id
        return (redId != null ? redId : "RED") + " vs " + (blackId != null ? blackId : "BLACK");
    }

    private void updatePaginationLabel() {
        if (paginationLabel == null) return;
        if (historyTotal <= 0) {
            paginationLabel.setText("暂无记录");
            return;
        }
        int start = historyCurrentPage * PAGE_SIZE + 1;
        int end = Math.min((historyCurrentPage + 1) * PAGE_SIZE, historyTotal);
        paginationLabel.setText("显示 " + start + "-" + end + " / " + historyTotal);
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
        int maxPage = historyTotal > 0 ? (historyTotal - 1) / PAGE_SIZE : 0;
        if (historyCurrentPage < maxPage) {
            historyCurrentPage++;
            loadHistorySessions();
        }
    }

    // ===== 新对局 =====

    @FXML
    private void onCreateNewGame() {
        try {
            Dialog<ButtonType> dialog = new Dialog<>();
            dialog.setTitle("新对局");
            dialog.initOwner(Main.getPrimaryStage());

            // stylesheets（补齐主题）
            URL globalCssUrl = getClass().getResource("/ui/resources/atlanta-nord-light.css");
            if (globalCssUrl != null) dialog.getDialogPane().getStylesheets().add(globalCssUrl.toExternalForm());
            URL pageCssUrl = getClass().getResource("/ui/resources/GameLobby.css");
            if (pageCssUrl != null) dialog.getDialogPane().getStylesheets().add(pageCssUrl.toExternalForm());

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ui/resources/components/NewGameDialog.fxml"));
            Parent content = loader.load();
            NewGameDialogController ctrl = loader.getController();

            // FEN 实时预览：仅当输入合法（或为空=默认开局）时更新左侧棋盘
            if (ctrl != null && gamePaneController != null) {
                ctrl.setOnValidFenChanged(fen -> {
                    // fen == null 表示默认开局
                    String previewFen = fen != null ? fen : core.Board.INITIAL_CODE.toString();
                    Platform.runLater(() -> gamePaneController.setFen(previewFen));
                });
            }

            dialog.getDialogPane().setContent(content);
            ButtonType ok = new ButtonType("创建", ButtonBar.ButtonData.OK_DONE);
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, ok);

            dialog.showAndWait().ifPresent(type -> {
                if (type != ok) return;

                NewGameDialogController.NewGameParams params = ctrl.buildParamsOrNull();
                if (params == null) {
                    ModernDialog.showError(Main.getPrimaryStage(), "参数错误", "FEN 无法解析，请检查后重试");
                    return;
                }

                TcpClient tcpClient = Main.getTcpClient();
                if (tcpClient == null) {
                    ModernDialog.showError(Main.getPrimaryStage(), "未连接", "请先登录并连接服务器");
                    return;
                }

                String invite = inviteUsernameField != null ? inviteUsernameField.getText().trim() : "";
                if (invite != null && invite.isBlank()) invite = null;

                if (invite != null) pendingInviteTarget = invite;

                tcpClient.createPending(params.isRed(), params.fen(), params.timed(), params.durationPerSide(), params.durationPerMove());
            });

            // 弹窗关闭后：把左侧预览恢复为默认开局（避免停留在某个手工 FEN 上）
            if (gamePaneController != null) {
                Platform.runLater(() -> gamePaneController.setFen(core.Board.INITIAL_CODE.toString()));
            }

        } catch (Exception e) {
            ModernDialog.showError(Main.getPrimaryStage(), "创建失败", e.getMessage());
        }
    }

    public void onPendingSessionCreated(TcpClient.PendingSessionInfo session) {
        Platform.runLater(() -> {
            if (pendingInviteTarget != null && !pendingInviteTarget.isBlank()) {
                TcpClient tcpClient = Main.getTcpClient();
                if (tcpClient != null) tcpClient.invite(readString(session, "sessionId"), pendingInviteTarget);
                pendingInviteTarget = null;
            }

            if (gamePaneController != null) {
                gamePaneController.setSessionId(readString(session, "sessionId"));
                String fen = readString(session, "fenCode");
                if (fen != null) gamePaneController.setFen(fen);
            }

            cachedReconnectState = ClientEventListener.getInstance().getCachedReconnectState();
            if (!isHistoryTab()) refreshNewGameListFromReconnectState();
        });
    }

    public void onPlayerJoined(String sessionId, String username) {
        Platform.runLater(() -> {
            cachedReconnectState = ClientEventListener.getInstance().getCachedReconnectState();
            if (!isHistoryTab()) refreshNewGameListFromReconnectState();
        });
    }

    public void onPlayerQuit(String sessionId) {
        Platform.runLater(() -> {
            cachedReconnectState = ClientEventListener.getInstance().getCachedReconnectState();
            if (!isHistoryTab()) refreshNewGameListFromReconnectState();
        });
    }

    public void onPlayerReadyChanged(String sessionId, String userId, boolean ready) {
        Platform.runLater(() -> {
            cachedReconnectState = ClientEventListener.getInstance().getCachedReconnectState();
            if (!isHistoryTab()) refreshNewGameListFromReconnectState();
        });
    }

    public void onSessionCancelled(String sessionId) {
        Platform.runLater(() -> {
            cachedReconnectState = ClientEventListener.getInstance().getCachedReconnectState();
            if (!isHistoryTab()) refreshNewGameListFromReconnectState();
        });
    }

    public void updateReconnectState(TcpClient.ReconnectState state) {
        this.cachedReconnectState = state;
        Platform.runLater(() -> {
            if (!isHistoryTab()) refreshNewGameListFromReconnectState();
        });
    }

    private void refreshNewGameListFromReconnectState() {
        if (sessionCardList == null) return;
        sessionCardList.getChildren().clear();

        if (cachedReconnectState == null) {
            showEmptyIfNeeded(true, "未加载到服务器状态");
            return;
        }

        List<LobbySessionCardModel> models = new ArrayList<>();

        if (cachedReconnectState.hasOngoingSession()) {
            TcpClient.GameSessionInfo s = readRecord(cachedReconnectState, "ongoingSession", TcpClient.GameSessionInfo.class);
            models.add(new LobbySessionCardModel(
                LobbySessionCardModel.Kind.ONGOING,
                readString(s, "sessionId"),
                "进行中",
                "Session " + readString(s, "sessionId"),
                readBoolean(s, "isTimed") ? ("计时 " + readInt(s, "durationPerSide") + "s") : "不计时",
                "轮到: " + readString(s, "currentSide"),
                readString(s, "fenCode"),
                readBoolean(s, "isTimed"),
                readInt(s, "durationPerSide"),
                readInt(s, "durationPerMove"),
                "进行中"
            ));
        }

        if (cachedReconnectState.hasPendingSession()) {
            TcpClient.PendingSessionInfo p = readRecord(cachedReconnectState, "pendingSession", TcpClient.PendingSessionInfo.class);
            models.add(new LobbySessionCardModel(
                LobbySessionCardModel.Kind.PENDING_CREATED,
                readString(p, "sessionId"),
                "待开始",
                "创建者: " + readString(p, "creatorUsername"),
                readBoolean(p, "isTimed") ? ("计时 " + readInt(p, "durationPerSide") + "s") : "不计时",
                p.isTargetJoined() ? ("对手: " + readString(p, "targetUsername")) : "未加入",
                readString(p, "fenCode"),
                readBoolean(p, "isTimed"),
                readInt(p, "durationPerSide"),
                readInt(p, "durationPerMove"),
                "等待"
            ));
        }

        for (TcpClient.PendingSessionInfo inv : readList(cachedReconnectState, "invitations", TcpClient.PendingSessionInfo.class)) {
            models.add(new LobbySessionCardModel(
                LobbySessionCardModel.Kind.INVITATION,
                readString(inv, "sessionId"),
                "收到邀请",
                readString(inv, "creatorUsername") + " 邀请你对弈",
                readBoolean(inv, "isTimed") ? ("计时 " + readInt(inv, "durationPerSide") + "s") : "不计时",
                readString(inv, "creatorSide"),
                readString(inv, "fenCode"),
                readBoolean(inv, "isTimed"),
                readInt(inv, "durationPerSide"),
                readInt(inv, "durationPerMove"),
                "待处理"
            ));
        }

        for (LobbySessionCardModel m : models) {
            sessionCardList.getChildren().add(createSessionCardNode(m));
        }

        showEmptyIfNeeded(models.isEmpty(), "暂无新对局/邀请");

        if (!models.isEmpty()) {
            previewModel(models.getFirst());
        }
    }

    private Parent createSessionCardNode(LobbySessionCardModel model) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ui/resources/components/SessionCard.fxml"));
            Parent node = loader.load();
            SessionCardController ctrl = loader.getController();

            ctrl.setModel(model);
            ctrl.setOnSelected(this::previewModel);
            ctrl.setOnPrimaryAction(this::primaryActionForModel);

            return node;
        } catch (Exception e) {
            return new Label(model.title());
        }
    }

    private void previewModel(LobbySessionCardModel model) {
        if (gamePaneController == null || model == null) return;
        gamePaneController.setSessionId(model.sessionId());
        if (model.previewFen() != null) gamePaneController.setFen(model.previewFen());

        String primary = switch (model.kind()) {
            case HISTORY -> "进入回放";
            case ONGOING -> "继续对局";
            case PENDING_CREATED -> "等待加入";
            case INVITATION -> "查看邀请";
        };
        gamePaneController.setPrimaryButtonText(primary);

        gamePaneController.setOnPrimaryAction(() -> {
            if (model.kind() == LobbySessionCardModel.Kind.HISTORY) {
                ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "回放加载（待实现）：请先使用旧回放入口");
            } else {
                Main.switchTo(Main.AppScene.CHESSBOARD);
            }
        });
    }

    private void primaryActionForModel(LobbySessionCardModel model) {
        TcpClient tcpClient = Main.getTcpClient();
        if (tcpClient == null) {
            ModernDialog.showError(Main.getPrimaryStage(), "未连接", "请先登录并连接服务器");
            return;
        }

        switch (model.kind()) {
            case INVITATION -> tcpClient.joinPending(model.sessionId());
            case PENDING_CREATED -> {
                String target = inviteUsernameField != null ? inviteUsernameField.getText().trim() : "";
                if (target == null || target.isBlank()) {
                    ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "请输入要邀请的用户名（右侧输入框）");
                    return;
                }
                tcpClient.invite(model.sessionId(), target);
                ModernDialog.showInfo(Main.getPrimaryStage(), "已发送", "已邀请 " + target);
            }
            case ONGOING -> Main.switchTo(Main.AppScene.CHESSBOARD);
            case HISTORY -> ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "回放（待实现）");
        }
    }

    private void showEmptyIfNeeded(boolean empty, String text) {
        if (emptyState == null || emptyStateText == null) return;
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        if (text != null) emptyStateText.setText(text);
    }

    // ==================== record 访问兼容层（用于 IDE 误报兜底） ====================

    private static <T> T readRecord(Object record, String componentName, Class<T> type) {
        Object v = readAny(record, componentName);
        return type.isInstance(v) ? type.cast(v) : null;
    }

    private static String readString(Object record, String componentName) {
        Object v = readAny(record, componentName);
        return v instanceof String s ? s : null;
    }

    private static String readStringOrEmpty(Object record, String componentName) {
        String s = readString(record, componentName);
        return s != null ? s : "";
    }

    private static int readInt(Object record, String componentName) {
        Object v = readAny(record, componentName);
        return v instanceof Number n ? n.intValue() : 0;
    }

    private static boolean readBoolean(Object record, String componentName) {
        Object v = readAny(record, componentName);
        return v instanceof Boolean b && b;
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> readList(Object record, String componentName, Class<T> elementType) {
        Object v = readAny(record, componentName);
        if (!(v instanceof List<?> list)) return List.of();
        // 只做浅过滤，避免 ClassCastException
        var out = new ArrayList<T>(list.size());
        for (Object o : list) {
            if (elementType.isInstance(o)) out.add((T) o);
        }
        return out;
    }

    private static Object readAny(Object record, String componentName) {
        if (record == null || componentName == null) return null;
        try {
            // 优先走 record component accessor（最快）
            var m = record.getClass().getMethod(componentName);
            return m.invoke(record);
        } catch (Exception ignored) {
        }
        try {
            // 兜底：通过 RecordComponent 找 accessor
            RecordComponent[] comps = record.getClass().getRecordComponents();
            if (comps == null) return null;
            for (RecordComponent c : comps) {
                if (componentName.equals(c.getName())) {
                    return c.getAccessor().invoke(record);
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }
}