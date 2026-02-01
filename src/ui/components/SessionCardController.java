package ui.components;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public class SessionCardController {

    @FXML private VBox root;
    @FXML private HBox titleBox;
    @FXML private HBox historyTitleBox;
    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label metaLeftLabel;
    @FXML private Label metaRightLabel;
    @FXML private Label statusLabel;
    @FXML private Label redPlayerLabel;
    @FXML private Label blackPlayerLabel;
    @FXML private FlowPane actionPane;

    private SessionCardModel model;
    private Consumer<SessionCardModel> onSelected;
    private BiConsumer<SessionCardModel, SessionCardAction> onAction;

    @FXML
    private void initialize() {
        if (root != null) {
            root.setOnMouseClicked(e -> {
                if (onSelected != null && model != null) {
                    onSelected.accept(model);
                }
            });
        }
    }

    public void setModel(SessionCardModel model) {
        this.model = model;
        refresh();
    }

    public SessionCardModel getModel() {
        return model;
    }

    public void setOnSelected(Consumer<SessionCardModel> onSelected) {
        this.onSelected = onSelected;
    }

    public void setOnAction(BiConsumer<SessionCardModel, SessionCardAction> onAction) {
        this.onAction = onAction;
    }

    private void refresh() {
        if (model == null) return;

        boolean isHistory = model.phase() == SessionCardModel.Phase.HISTORY;

        // 切换标题区域显示
        if (titleBox != null && historyTitleBox != null) {
            titleBox.setVisible(!isHistory);
            titleBox.setManaged(!isHistory);
            historyTitleBox.setVisible(isHistory);
            historyTitleBox.setManaged(isHistory);
        }

        if (isHistory) {
            // 历史对局：根据 isRedFirst 决定左右顺序
            // 先手在左，后手在右
            String leftPlayer = model.isRedFirst() ? model.redPlayerName() : model.blackPlayerName();
            String rightPlayer = model.isRedFirst() ? model.blackPlayerName() : model.redPlayerName();
            
            if (redPlayerLabel != null) redPlayerLabel.setText(nullToEmpty(leftPlayer));
            if (blackPlayerLabel != null) blackPlayerLabel.setText(nullToEmpty(rightPlayer));
            
            // 副标题显示中文结果
            if (subtitleLabel != null) subtitleLabel.setText(SessionCardModel.translateStatus(model.statusText()));
        } else {
            // 普通卡片
            if (titleLabel != null) titleLabel.setText(nullToEmpty(model.title()));
            if (subtitleLabel != null) subtitleLabel.setText(nullToEmpty(model.subtitle()));
            if (statusLabel != null) statusLabel.setText(nullToEmpty(model.statusText()));
        }

        if (metaLeftLabel != null) metaLeftLabel.setText(isHistory ? SessionCardModel.translateStatus(model.metaLeft()) : nullToEmpty(model.metaLeft()));
        if (metaRightLabel != null) metaRightLabel.setText(nullToEmpty(model.metaRight()));

        if (actionPane != null) {
            actionPane.getChildren().clear();
            List<SessionCardAction> actions = SessionCardAction.forModel(model);
            for (SessionCardAction action : actions) {
                Button btn = createActionButton(action);
                actionPane.getChildren().add(btn);
            }
        }
    }

    private Button createActionButton(SessionCardAction action) {
        Button btn = new Button(action.text());

        if (!action.styleClass().isEmpty()) {
            btn.getStyleClass().add(action.styleClass());
        }

        if (action.secondary()) {
            btn.getStyleClass().add("flat");
        }

        btn.setOnAction(e -> {
            e.consume();
            if (onAction != null && model != null) {
                onAction.accept(model, action);
            }
        });

        return btn;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}