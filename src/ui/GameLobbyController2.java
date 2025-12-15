package ui;

import client.HttpsClient;
import client.TcpClient;
import client.HttpsClient.SessionSummary;
import core.Board;
import core.FENCode;
import core.Location;
import core.MoveOnBoard;
import core.PieceOnBoard;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import ui.components.ChessBoardPanel;
import ui.components.NewGameDialogController;
import ui.components.SessionCardAction;
import ui.components.SessionCardController;
import ui.components.SessionCardModel;
import ui.LobbyStateManager.LobbyState;
import ui.LobbyStateManager.ChangeReason;
import ui.components.ModernDialog;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;import java.net.URL;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

/**
 * 游戏大厅控制器 v2 - 使用统一的 ChessBoardPanel 组件
 * 
 * 数据流：
 * 1. 状态管理：订阅 LobbyStateManager 的状态变化
 * 2. 预览更新：通过 ChessBoardPanel 设置 FEN、玩家名等
 * 3. 历史详情：通过 HttpsClient.getSessionDetail() 获取走步历史
 */
public class GameLobbyController2 implements Initializable, LobbyStateManager.StateChangeListener {

    // ===== 左侧：统一棋盘面板 =====
    @FXML private VBox leftPane;
    private ChessBoardPanel chessBoardPanel;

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

    // 缓存待邀请用户名
    private String pendingInviteTarget;

    // 当前预览的 SessionId
    private String currentPreviewSessionId;

    // 缓存历史 FEN 列表（用于回放）
    private final List<String> currentHistoryFenList = new ArrayList<>();
    
    // 历史回放状态
    private final List<core.MoveOnBoardNotated> currentHistoryMoves = new ArrayList<>();
    private int currentHistoryStep = -1;  // -1 表示初始局面
    private boolean isRedFirst = true;  // 当前历史对局的先手方

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        ClientEventListener.getInstance().setGameLobbyController2(this);

        // 创建并添加 ChessBoardPanel
        chessBoardPanel = new ChessBoardPanel();
        chessBoardPanel.setMode(ChessBoardPanel.DisplayMode.PREVIEW);
        chessBoardPanel.setPrimaryButtonText("进入棋盘");
        chessBoardPanel.setOnPrimaryAction(() -> Main.switchTo(Main.AppScene.CHESSBOARD));
        
        // 隐藏操作按钮（预览模式不需要）
        chessBoardPanel.setToolButtonsVisible(true);
        
        // 历史步骤点击回调
        chessBoardPanel.setOnHistoryStepSelected(this::onHistoryStepSelected);
        
        // 添加到左侧面板
        if (leftPane != null) {
            leftPane.getChildren().clear();
            leftPane.getChildren().add(chessBoardPanel);
            VBox.setVgrow(chessBoardPanel, javafx.scene.layout.Priority.ALWAYS);
        }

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

        // 初始化数据
        loadHistorySessions();
    }

    // ==================== LobbyStateManager.StateChangeListener ====================

    @Override
    public void onStateChanged(LobbyState newState, ChangeReason reason) {
        if (!isHistoryTab()) {
            refreshNewGameList();
        }

        // 预览最新的 pending/ongoing
        if (chessBoardPanel != null) {
            if (newState.hasOngoing()) {
                var s = newState.ongoingSession();
                currentPreviewSessionId = s.sessionId();
                chessBoardPanel.setFen(s.fenCode());
                chessBoardPanel.setRedPlayerName(s.redPlayerName());
                chessBoardPanel.setBlackPlayerName(s.blackPlayerName());
                chessBoardPanel.setMode(ChessBoardPanel.DisplayMode.PREVIEW);
                chessBoardPanel.setPrimaryButtonText("继续对局");
                chessBoardPanel.setOnPrimaryAction(() -> {
                    ClientEventListener.getInstance().setPendingGameStart(s);
                    Main.switchTo(Main.AppScene.CHESSBOARD);
                });
            } else if (newState.hasPending()) {
                var p = newState.pendingSession();
                currentPreviewSessionId = p.sessionId();
                if (p.fenCode() != null) chessBoardPanel.setFen(p.fenCode());
                chessBoardPanel.setRedPlayerName(null);
                chessBoardPanel.setBlackPlayerName(null);
                chessBoardPanel.setMode(ChessBoardPanel.DisplayMode.PREVIEW);
                chessBoardPanel.setPrimaryButtonText("等待开始");
            }
        }
    }

    private boolean isHistoryTab() {
        return tabHistory != null && tabHistory.isSelected();
    }

    @FXML
    private void onTabChanged() {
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

        if (tabHistory != null && tabNewGame != null) {
            tabHistory.setDisable(history);
            tabNewGame.setDisable(!history);
        }
    }

    // ===== 用户菜单 =====

    @FXML
    private void onLogout() {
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

    /**
     * Called when user presses Enter in the history search box.
     */
    @FXML
    private void onHistorySearch() {
        historyCurrentPage = 0;
        loadHistorySessions();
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

            URL globalCssUrl = getClass().getResource("/ui/resources/atlanta-nord-light.css");
            if (globalCssUrl != null) dialog.getDialogPane().getStylesheets().add(globalCssUrl.toExternalForm());
            URL pageCssUrl = getClass().getResource("/ui/resources/GameLobby.css");
            if (pageCssUrl != null) dialog.getDialogPane().getStylesheets().add(pageCssUrl.toExternalForm());

            FXMLLoader loader = new FXMLLoader(getClass().getResource("/ui/resources/components/NewGameDialog.fxml"));
            Parent content = loader.load();
            NewGameDialogController ctrl = loader.getController();

            // FEN 实时预览
            if (ctrl != null && chessBoardPanel != null) {
                ctrl.setOnValidFenChanged(fen -> {
                    String previewFen = fen != null ? fen : Board.INITIAL_CODE.toString();
                    Platform.runLater(() -> chessBoardPanel.setFen(previewFen));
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

            // 弹窗关闭后恢复默认预览
            if (chessBoardPanel != null) {
                Platform.runLater(() -> chessBoardPanel.setFen(Board.INITIAL_CODE.toString()));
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
        if (chessBoardPanel == null || model == null) return;
        
        currentPreviewSessionId = model.sessionId();
        if (model.previewFen() != null) chessBoardPanel.setFen(model.previewFen());

        // 清空历史记录
        chessBoardPanel.clearHistory();

        String primary = switch (model.phase()) {
            case HISTORY -> "返回大厅";  // 历史对局不需要"进入回放"按钮
            case ONGOING -> "继续对局";
            case PENDING_WAITING, PENDING_JOINED -> "等待开始";
            case INVITATION -> "查看邀请";
        };
        chessBoardPanel.setPrimaryButtonText(primary);

        // 如果是历史对局，加载详情
        if (model.phase() == SessionCardModel.Phase.HISTORY) {
            chessBoardPanel.setMode(ChessBoardPanel.DisplayMode.REPLAY);
            loadSessionDetail(model.sessionId());
        } else {
            chessBoardPanel.setMode(ChessBoardPanel.DisplayMode.PREVIEW);
        }

        chessBoardPanel.setOnPrimaryAction(() -> {
            if (model.phase() == SessionCardModel.Phase.HISTORY) {
                ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "可在左侧历史记录中点击查看对应局面");
            } else if (model.phase() == SessionCardModel.Phase.ONGOING) {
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

    private void onHistoryStepSelected(int stepIndex) {
        // stepIndex 是走步的索引（0-based）
        // 对应的 FEN 在 currentHistoryFenList[stepIndex + 1]（因为 [0] 是初始局面）
        if (stepIndex < 0 || stepIndex >= currentHistoryMoves.size()) return;
        
        currentHistoryStep = stepIndex;
        int fenIndex = stepIndex + 1;  // +1 因为 FEN 列表包含初始局面
        
        if (fenIndex < currentHistoryFenList.size()) {
            chessBoardPanel.setFen(currentHistoryFenList.get(fenIndex));
        }
    }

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
                var sessionSummary = success.session();
                if (sessionSummary == null) return;

                // 保存先手信息
                isRedFirst = sessionSummary.isRedFirst();

                // 根据 isRedFirst 选择初始 FEN
                FENCode initialFen = isRedFirst ? Board.INITIAL_CODE : FENCode.INITIAL_CODE_BLACK_FIRST;

                // 清空并重建历史数据
                currentHistoryMoves.clear();
                currentHistoryFenList.clear();
                currentHistoryFenList.add(initialFen.toString());

                String currentFen = initialFen.toString();

                // 处理所有走步，构建 FEN 历史和走步列表
                for (var action : success.actions()) {
                    if (action instanceof HttpsClient.ActionRecord.Init init) {
                        if (init.fenCode() != null && !init.fenCode().isEmpty()) {
                            currentHistoryFenList.set(0, init.fenCode());
                            currentFen = init.fenCode();
                        }
                    } else if (action instanceof HttpsClient.ActionRecord.Move move) {
                        try {
                            Board board = new Board(new FENCode(currentFen));
                            Location from = new Location(move.fromX(), move.fromY());
                            Location to = new Location(move.toX(), move.toY());
                            PieceOnBoard piece = board.at(from);
                            if (piece != null) {
                                // 创建带标注的走步
                                core.MoveOnBoardNotated notated = new core.MoveOnBoardNotated(piece, to);
                                currentHistoryMoves.add(notated);
                                
                                // 执行走步并保存 FEN
                                board.move(new MoveOnBoard(piece, to));
                                currentFen = new FENCode(board).toString();
                                currentHistoryFenList.add(currentFen);
                            }
                        } catch (Exception ex) {
                            System.err.println("处理走步失败: " + ex.getMessage());
                        }
                    }
                }

                // 初始化回放状态：显示最后一步
                currentHistoryStep = currentHistoryMoves.size() - 1;

                // 更新 UI
                Platform.runLater(() -> {
                    chessBoardPanel.setRedPlayerName(sessionSummary.redPlayerName());
                    chessBoardPanel.setBlackPlayerName(sessionSummary.blackPlayerName());
                    
                    // 显示历史走步列表，传入 isRedFirst
                    chessBoardPanel.refreshHistoryFromMoves(currentHistoryMoves, isRedFirst);
                    
                    // 显示最终局面
                    if (!currentHistoryFenList.isEmpty()) {
                        chessBoardPanel.setFen(currentHistoryFenList.get(currentHistoryFenList.size() - 1));
                    }
                    
                    // 设置 FEN 列表用于导航
                    chessBoardPanel.setHistoryFenList(currentHistoryFenList);
                });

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

    // ==================== record 访问兼容层 ====================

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
        var out = new ArrayList<T>(list.size());
        for (Object o : list) {
            if (elementType.isInstance(o)) out.add((T) o);
        }
        return out;
    }

    private static Object readAny(Object record, String componentName) {
        if (record == null || componentName == null) return null;
        try {
            var m = record.getClass().getMethod(componentName);
            return m.invoke(record);
        } catch (Exception ignored) {
        }
        try {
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
