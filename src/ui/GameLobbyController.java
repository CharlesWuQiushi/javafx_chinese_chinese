package ui;

import client.HttpsClient;
import client.TcpClient;
import client.HttpsClient.SessionSummary;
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
import ui.components.ModernDialog;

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
                gamePaneController.setRedPlayerName(s.redPlayerName());
                gamePaneController.setBlackPlayerName(s.blackPlayerName());
            } else if (newState.hasPending()) {
                var p = newState.pendingSession();
                gamePaneController.setSessionId(p.sessionId());
                if (p.fenCode() != null) gamePaneController.setFen(p.fenCode());
                // pending session 玩家名称设置
                gamePaneController.setRedPlayerName(null);
                gamePaneController.setBlackPlayerName(null);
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
                    renderHistoryCards(readList(s, "sessions", SessionSummary.class));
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

    private void renderHistoryCards(List<SessionSummary> sessions) {
        if (sessionCardList == null) return;
        sessionCardList.getChildren().clear();

        List<SessionCardModel> models = new ArrayList<>();
        for (SessionSummary s : sessions) {
            String sessionId = readString(s, "sessionId");
            String redPlayerName = readStringOrEmpty(s, "redPlayerName");
            String blackPlayerName = readStringOrEmpty(s, "blackPlayerName");
            String status = readStringOrEmpty(s, "status");
            String createdAt = readStringOrEmpty(s, "createdAt");
            int idx = createdAt.lastIndexOf(':');
            createdAt = idx > 0 ? createdAt.substring(0, idx) : createdAt;
            String fenCode = readString(s, "fenCode");
            boolean isRedFirst = s.isRedFirst();
            models.add(SessionCardModel.fromHistory(sessionId, redPlayerName, blackPlayerName, status, createdAt, fenCode, isRedFirst));
        }

        for (SessionCardModel m : models) {
            sessionCardList.getChildren().add(createSessionCardNode(m));
        }

        showEmptyIfNeeded(models.isEmpty(), "暂无历史对局");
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

                tcpClient.createPending(params.isRed(), params.fen(), params.timed(), params.durationPerSide(), params.durationPerMove(), params.isRedFirst());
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
                if (tcpClient != null) tcpClient.invite(session.sessionId(), pendingInviteTarget);
                pendingInviteTarget = null;
            }
        });
    }
    private void refreshNewGameList() {
        if (sessionCardList == null) return;
        sessionCardList.getChildren().clear();

        LobbyState state = stateManager.getState();
        List<SessionCardModel> models = new ArrayList<>();

        if (state.hasOngoing()) {
            models.add(SessionCardModel.fromOngoing(state.ongoingSession()));
        }

        if (state.hasPending()) {
            models.add(SessionCardModel.fromPending(state.pendingSession()));
        }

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
        
        // 清空历史记录
        gamePaneController.clearHistory();

        String primary = switch (model.phase()) {
            case HISTORY -> "进入回放";
            case ONGOING -> "继续对局";
            case PENDING_WAITING, PENDING_JOINED -> "等待开始";
            case INVITATION -> "查看邀请";
        };
        gamePaneController.setPrimaryButtonText(primary);
        
        // 如果是历史对局，请求详情并显示完整对局记录
        if (model.phase() == SessionCardModel.Phase.HISTORY) {
            loadSessionDetail(model.sessionId());
        }

        gamePaneController.setOnPrimaryAction(() -> {
            if (model.phase() == SessionCardModel.Phase.HISTORY) {
                // 历史对局回放暂时保持简单提示
                ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "可在左侧历史记录中点击查看对应局面");
            } else if (model.phase() == SessionCardModel.Phase.ONGOING) {
                // 从 stateManager 获取 ongoing session 并设置到 ClientEventListener
                var state = stateManager.getState();
                if (state != null && state.hasOngoing()) {
                    ClientEventListener.getInstance().setPendingGameStart(state.ongoingSession());
                    Main.switchTo(Main.AppScene.CHESSBOARD);
                } else {
                    ModernDialog.showError(Main.getPrimaryStage(), "错误", "没有进行中的对局");
                }
            } else {
                Main.switchTo(Main.AppScene.CHESSBOARD);
            }
        });
    }
    
    // 缓存当前历史对局的 FEN 列表（用于回放）
    private List<String> currentHistoryFenList = new ArrayList<>();
    
    /**
     * 加载历史对局详情
     */
    private void loadSessionDetail(String sessionId) {
        Task<HttpsClient.SessionDetailResult> task = new Task<>() {
            @Override
            protected HttpsClient.SessionDetailResult call() {
                HttpsClient httpsClient = Main.getHttpsClient();
                if (httpsClient == null) return null;
                return httpsClient.getSessionDetail(sessionId);
            }
        };
        
        task.setOnSucceeded(e -> {
            var result = task.getValue();
            if (result == null) return;
            
            if (result instanceof HttpsClient.SessionDetailResult.Success success) {
                // 解析走步历史
                List<String> moveNotations = new ArrayList<>();
                currentHistoryFenList.clear();
                currentHistoryFenList.add(core.Board.INITIAL_CODE.toString()); // 初始局面
                
                String currentFen = core.Board.INITIAL_CODE.toString();
                
                for (var action : success.actions()) {
                    if (action instanceof HttpsClient.ActionRecord.Move move) {
                        // 使用中文表示法
                        String notation = move.notationChn() != null ? move.notationChn() 
                            : String.format("(%d,%d)->(%d,%d)", move.fromX(), move.fromY(), move.toX(), move.toY());
                        moveNotations.add(notation);
                        
                        // 应用走步获取新 FEN
                        try {
                            core.Board board = new core.Board(new core.FENCode(currentFen));
                            core.Location from = new core.Location(move.fromX(), move.fromY());
                            core.Location to = new core.Location(move.toX(), move.toY());
                            core.PieceOnBoard piece = board.at(from);
                            if (piece != null) {
                                board.move(new core.MoveOnBoard(piece, to));
                                currentFen = new core.FENCode(board).toString();
                            }
                        } catch (Exception ex) {
                            // 保持上一个 FEN
                        }
                        currentHistoryFenList.add(currentFen);
                    } else if (action instanceof HttpsClient.ActionRecord.Init init) {
                        if (init.fenCode() != null && !init.fenCode().isEmpty()) {
                            currentHistoryFenList.set(0, init.fenCode());
                            currentFen = init.fenCode();
                        }
                    }
                }
                
                // 更新历史列表
                gamePaneController.setHistoryMoves(moveNotations);
                
                // 设置点击回调 - 跳转到对应局面
                gamePaneController.setOnHistorySelected(index -> {
                    if (index >= 0 && index < currentHistoryFenList.size()) {
                        // 点击的是第 index 步，对应 FEN 列表的 index+1 位置
                        int fenIndex = index + 1;
                        if (fenIndex < currentHistoryFenList.size()) {
                            gamePaneController.setFen(currentHistoryFenList.get(fenIndex));
                        }
                    }
                });
                
                // 设置玩家名称
                if (success.session() != null) {
                    gamePaneController.setRedPlayerName(success.session().redPlayerName());
                    gamePaneController.setBlackPlayerName(success.session().blackPlayerName());
                }
                
            } else if (result instanceof HttpsClient.SessionDetailResult.Failure failure) {
                System.err.println("获取对局详情失败: " + failure.error());
            }
        });
        
        task.setOnFailed(e -> {
            System.err.println("获取对局详情异常: " + task.getException());
        });
        
        new Thread(task).start();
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
                tcpClient.setReady(ready.sessionId(), !ready.currentlyReady());
            }
            case SessionCardAction.Continue cont -> {
                // 从 stateManager 获取 ongoing session 并设置到 ClientEventListener
                var state = stateManager.getState();
                if (state != null && state.hasOngoing()) {
                    ClientEventListener.getInstance().setPendingGameStart(state.ongoingSession());
                    Main.switchTo(Main.AppScene.CHESSBOARD);
                } else {
                    ModernDialog.showError(Main.getPrimaryStage(), "错误", "没有进行中的对局");
                }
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