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
import ui.components.NewGameDialogController;
import ui.components.SessionCardAction;
import ui.components.SessionCardController;
import ui.components.SessionCardModel;
import ui.LobbyStateManager.LobbyState;
import ui.LobbyStateManager.ChangeReason;

import java.net.URL;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

/**
 * 全新大厅页控制器：
 * - 左侧：GamePane（棋盘预览 + 操作条 + 右侧历史/计时占位）
 * - 右侧：对局列表（历史/新对局）
 * 
 * <p>通过订阅 {@link LobbyStateManager} 实现状态驱动的 UI 刷新。
 */
public class GameLobbyController implements Initializable, LobbyStateManager.StateChangeListener {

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

    // 状态管理器
    private final LobbyStateManager stateManager = LobbyStateManager.getInstance();

    // 历史分页
    private int historyCurrentPage = 0;
    private static final int PAGE_SIZE = 20;
    private int historyTotal = 0;

    // 缓存待邀请用户名：等待 SessionCreated 后发送 invite
    private String pendingInviteTarget;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        ClientEventListener.getInstance().setGameLobbyController(this);

        // 订阅状态变化
        stateManager.addListener(this);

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
            else refreshNewGameList();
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
        loadHistorySessions();
    }

    // ==================== LobbyStateManager.StateChangeListener ====================

    @Override
    public void onStateChanged(LobbyState newState, ChangeReason reason) {
        // 只要不是 history tab，就刷新新对局列表
        if (!isHistoryTab()) {
            refreshNewGameList();
        }

        // 特殊处理：预览最新的 pending/ongoing
        if (gamePaneController != null) {
            if (newState.hasOngoing()) {
                var s = newState.ongoingSession();
                gamePaneController.setSessionId(s.sessionId());
                gamePaneController.setFen(s.fenCode());
            } else if (newState.hasPending()) {
                var p = newState.pendingSession();
                gamePaneController.setSessionId(p.sessionId());
                if (p.fenCode() != null) gamePaneController.setFen(p.fenCode());
            }
        }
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
        // 取消订阅
        stateManager.removeListener(this);

        TcpClient tcp = Main.getTcpClient();
        if (tcp != null) {
            try {
                tcp.close();
            } catch (Exception ignored) {
            }
        }
        Main.setTcpClient(null);
        Main.setCurrentUser(null);
        stateManager.clear();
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

        List<SessionCardModel> models = new ArrayList<>();
        for (HttpsClient.SessionSummary s : sessions) {
            String sessionId = readString(s, "sessionId");
            String opponent = opponentOf(s);
            String status = readStringOrEmpty(s, "status");
            String createdAt = readStringOrEmpty(s, "createdAt");
            String fenCode = readString(s, "fenCode");
            models.add(SessionCardModel.fromHistory(sessionId, opponent, status, createdAt, fenCode));
        }

        for (SessionCardModel m : models) {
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

    /**
     * 由 ClientEventListener 调用：PendingSession 创建后发送待处理邀请
     */
    public void onPendingSessionCreated(TcpClient.PendingSessionInfo session) {
        Platform.runLater(() -> {
            if (pendingInviteTarget != null && !pendingInviteTarget.isBlank()) {
                TcpClient tcpClient = Main.getTcpClient();
                if (tcpClient != null) tcpClient.invite(session.sessionId(), pendingInviteTarget);
                pendingInviteTarget = null;
            }
        });
    }

    /**
     * 刷新"新对局"列表，基于 LobbyStateManager 的当前状态
     */
    private void refreshNewGameList() {
        if (sessionCardList == null) return;
        sessionCardList.getChildren().clear();

        LobbyState state = stateManager.getState();
        List<SessionCardModel> models = new ArrayList<>();

        // 进行中的对局
        if (state.hasOngoing()) {
            models.add(SessionCardModel.fromOngoing(state.ongoingSession()));
        }

        // 待开始的对局
        if (state.hasPending()) {
            models.add(SessionCardModel.fromPending(state.pendingSession()));
        }

        // 收到的邀请
        for (var inv : state.invitations()) {
            models.add(SessionCardModel.fromInvitation(inv));
        }

        for (SessionCardModel m : models) {
            sessionCardList.getChildren().add(createSessionCardNode(m));
        }

        showEmptyIfNeeded(models.isEmpty(), "暂无新对局/邀请");

        if (!models.isEmpty()) {
            previewModel(models.getFirst());
        }
    }

    private Parent createSessionCardNode(SessionCardModel model) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ui/resources/components/SessionCard.fxml"));
            Parent node = loader.load();
            SessionCardController ctrl = loader.getController();

            ctrl.setModel(model);
            ctrl.setOnSelected(this::previewModel);
            ctrl.setOnAction(this::handleSessionCardAction);

            return node;
        } catch (Exception e) {
            return new Label(model.title());
        }
    }

    private void previewModel(SessionCardModel model) {
        if (gamePaneController == null || model == null) return;
        gamePaneController.setSessionId(model.sessionId());
        if (model.previewFen() != null) gamePaneController.setFen(model.previewFen());

        String primary = switch (model.phase()) {
            case HISTORY -> "进入回放";
            case ONGOING -> "继续对局";
            case PENDING_WAITING, PENDING_JOINED -> "等待开始";
            case INVITATION -> "查看邀请";
        };
        gamePaneController.setPrimaryButtonText(primary);

        gamePaneController.setOnPrimaryAction(() -> {
            if (model.phase() == SessionCardModel.Phase.HISTORY) {
                ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "回放加载（待实现）：请先使用旧回放入口");
            } else {
                Main.switchTo(Main.AppScene.CHESSBOARD);
            }
        });
    }

    /**
     * 处理 SessionCard 动作回调
     */
    private void handleSessionCardAction(SessionCardModel model, SessionCardAction action) {
        TcpClient tcpClient = Main.getTcpClient();
        if (tcpClient == null) {
            ModernDialog.showError(Main.getPrimaryStage(), "未连接", "请先登录并连接服务器");
            return;
        }

        switch (action) {
            case SessionCardAction.Join join -> {
                tcpClient.joinPending(join.sessionId());
            }
            case SessionCardAction.Decline decline -> {
                tcpClient.declineInvitation(decline.sessionId());
                // 本地状态更新将由 ServerEvent.InvitationDeclined (或类似确认) 触发
                // 但为了即时反馈，也可以先移除
                stateManager.onInvitationRemoved(decline.sessionId());
            }
            case SessionCardAction.Invite invite -> {
                String target = inviteUsernameField != null ? inviteUsernameField.getText().trim() : "";
                if (target == null || target.isBlank()) {
                    ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "请输入要邀请的用户名（右侧输入框）");
                    return;
                }
                tcpClient.invite(invite.sessionId(), target);
            }
            case SessionCardAction.Abandon abandon -> {
                tcpClient.abandonPending(abandon.sessionId());
            }
            case SessionCardAction.Quit quit -> {
                tcpClient.quitPending(quit.sessionId());
            }
            case SessionCardAction.Ready ready -> {
                // currentlyReady 表示当前状态，点击后切换到相反状态
                tcpClient.setReady(ready.sessionId(), !ready.currentlyReady());
            }
            case SessionCardAction.Continue cont -> {
                Main.switchTo(Main.AppScene.CHESSBOARD);
            }
            case SessionCardAction.Replay replay -> {
                ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "回放（待实现）");
            }
            case SessionCardAction.ViewDetails details -> {
                ModernDialog.showInfo(Main.getPrimaryStage(), "对局详情", "Session ID: " + details.sessionId());
            }
        }
    }

    private void showEmptyIfNeeded(boolean empty, String text) {
        if (emptyState == null || emptyStateText == null) return;
        emptyState.setVisible(empty);
        emptyState.setManaged(empty);
        if (text != null) emptyStateText.setText(text);
    }

    // ==================== record 访问兼容层（用于 IDE 误报兜底） ====================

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