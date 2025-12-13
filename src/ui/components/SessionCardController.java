package ui.components;

import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;

import java.util.function.Consumer;

/**
 * 右侧对局列表的“卡片条目”组件控制器。
 *
 * 交互：
 * - 整张卡点击：触发 onSelected
 * - 右侧可选操作按钮：触发 onAction
 */
public class SessionCardController {

    @FXML private HBox root;
    @FXML private Label titleLabel;
    @FXML private Label subtitleLabel;
    @FXML private Label metaLeftLabel;
    @FXML private Label metaRightLabel;
    @FXML private Label statusLabel;
    @FXML private Button primaryActionButton;

    private LobbySessionCardModel model;
    private Consumer<LobbySessionCardModel> onSelected;
    private Consumer<LobbySessionCardModel> onPrimaryAction;

    @FXML
    private void initialize() {
        if (root != null) {
            root.setOnMouseClicked(e -> {
                if (onSelected != null && model != null) onSelected.accept(model);
            });
        }
    }

    public void setModel(LobbySessionCardModel model) {
        this.model = model;
        refresh();
    }

    public LobbySessionCardModel getModel() {
        return model;
    }

    public void setOnSelected(Consumer<LobbySessionCardModel> onSelected) {
        this.onSelected = onSelected;
    }

    public void setOnPrimaryAction(Consumer<LobbySessionCardModel> onPrimaryAction) {
        this.onPrimaryAction = onPrimaryAction;
    }

    @FXML
    private void onPrimaryAction(ActionEvent e) {
        e.consume();
        if (onPrimaryAction != null && model != null) onPrimaryAction.accept(model);
    }

    private void refresh() {
        if (model == null) return;
        if (titleLabel != null) titleLabel.setText(nullToEmpty(model.title()));
        if (subtitleLabel != null) subtitleLabel.setText(nullToEmpty(model.subtitle()));
        if (metaLeftLabel != null) metaLeftLabel.setText(nullToEmpty(model.metaLeft()));
        if (metaRightLabel != null) metaRightLabel.setText(nullToEmpty(model.metaRight()));
        if (statusLabel != null) statusLabel.setText(nullToEmpty(model.statusText()));

        if (primaryActionButton != null) {
            String text = switch (model.kind()) {
                case HISTORY -> "回放";
                case ONGOING -> "继续";
                case PENDING_CREATED -> "邀请";
                case INVITATION -> "加入";
            };
            primaryActionButton.setText(text);
            primaryActionButton.setVisible(true);
            primaryActionButton.setManaged(true);
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
