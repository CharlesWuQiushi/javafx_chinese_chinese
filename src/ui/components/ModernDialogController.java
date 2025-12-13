package ui.components;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.IOException;

/**
 * 现代化对话框控制器（FXML 版本）
 * 
 * <p>支持多种对话框类型：
 * <ul>
 *     <li>INFO - 普通信息提示</li>
 *     <li>SUCCESS - 成功提示</li>
 *     <li>WARNING - 警告提示</li>
 *     <li>ERROR - 错误提示</li>
 *     <li>CONFIRM - 确认对话框（双按钮）</li>
 * </ul>
 * 
 * <p>使用 Builder 模式配置：
 * <pre>
 * ModernDialogController.builder()
 *     .owner(stage)
 *     .type(DialogType.CONFIRM)
 *     .title("确认删除")
 *     .message("此操作不可恢复，是否继续？")
 *     .onConfirm(() -> doDelete())
 *     .show();
 * </pre>
 */
public class ModernDialogController {

    public enum DialogType {
        INFO, SUCCESS, WARNING, ERROR, CONFIRM
    }

    // Unicode 符号（用于图标）
    private static final String ICON_INFO = "ℹ";      // U+2139
    private static final String ICON_SUCCESS = "✓";   // U+2713
    private static final String ICON_WARNING = "⚠";   // U+26A0
    private static final String ICON_ERROR = "✕";     // U+2715
    private static final String ICON_CONFIRM = "?";   // U+003F

    @FXML private VBox root;
    @FXML private HBox headerBox;
    @FXML private Label iconLabel;
    @FXML private Label titleLabel;
    @FXML private Label messageLabel;
    @FXML private VBox contentArea;
    @FXML private HBox buttonBar;
    @FXML private Button primaryButton;
    @FXML private Button secondaryButton;

    private Stage dialog;
    private boolean confirmed = false;
    private Runnable onConfirmAction;
    private Runnable onCancelAction;

    @FXML
    private void initialize() {
        // 默认隐藏自定义内容区
        contentArea.setVisible(false);
        contentArea.setManaged(false);
    }

    // ========== Builder 模式 ==========

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private Stage owner;
        private DialogType type = DialogType.INFO;
        private String title = "";
        private String message = "";
        private String primaryText = "确定";
        private String secondaryText = "取消";
        private boolean largeText = false;
        private Node customContent;
        private Runnable onConfirm;
        private Runnable onCancel;

        public Builder owner(Stage owner) {
            this.owner = owner;
            return this;
        }

        public Builder type(DialogType type) {
            this.type = type;
            return this;
        }

        public Builder title(String title) {
            this.title = title;
            return this;
        }

        public Builder message(String message) {
            this.message = message;
            return this;
        }

        public Builder primaryText(String text) {
            this.primaryText = text;
            return this;
        }

        public Builder secondaryText(String text) {
            this.secondaryText = text;
            return this;
        }

        public Builder largeText(boolean large) {
            this.largeText = large;
            return this;
        }

        public Builder customContent(Node content) {
            this.customContent = content;
            return this;
        }

        public Builder onConfirm(Runnable action) {
            this.onConfirm = action;
            return this;
        }

        public Builder onCancel(Runnable action) {
            this.onCancel = action;
            return this;
        }

        /**
         * 构建并显示对话框（阻塞）
         * @return 用户是否点击了确认按钮
         */
        public boolean show() {
            try {
                FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/ui/resources/components/ModernDialog.fxml")
                );
                VBox root = loader.load();
                ModernDialogController controller = loader.getController();

                controller.configure(this);
                controller.showAndWait();

                return controller.confirmed;
            } catch (IOException e) {
                e.printStackTrace();
                return false;
            }
        }

        /**
         * 构建并显示对话框（非阻塞）
         */
        public void showAsync() {
            try {
                FXMLLoader loader = new FXMLLoader(
                    getClass().getResource("/ui/resources/components/ModernDialog.fxml")
                );
                VBox root = loader.load();
                ModernDialogController controller = loader.getController();

                controller.configure(this);
                controller.dialog.show();
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

    // ========== 内部配置方法 ==========

    private void configure(Builder config) {
        // 创建 Stage
        dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        if (config.owner != null) {
            dialog.initOwner(config.owner);
        }
        dialog.initStyle(StageStyle.TRANSPARENT);

        // 配置类型（图标 + 颜色）
        configureType(config.type);

        // 标题和消息
        titleLabel.setText(config.title);
        messageLabel.setText(config.message);

        if (config.largeText) {
            messageLabel.getStyleClass().add("text-large");
        }

        // 自定义内容
        if (config.customContent != null) {
            contentArea.getChildren().add(config.customContent);
            contentArea.setVisible(true);
            contentArea.setManaged(true);
        }

        // 按钮
        primaryButton.setText(config.primaryText);
        this.onConfirmAction = config.onConfirm;
        this.onCancelAction = config.onCancel;

        primaryButton.setOnAction(e -> {
            confirmed = true;
            if (onConfirmAction != null) {
                onConfirmAction.run();
            }
            dialog.close();
        });

        // 确认类型显示取消按钮
        if (config.type == DialogType.CONFIRM) {
            secondaryButton.setText(config.secondaryText);
            secondaryButton.setVisible(true);
            secondaryButton.setManaged(true);
            secondaryButton.setOnAction(e -> {
                confirmed = false;
                if (onCancelAction != null) {
                    onCancelAction.run();
                }
                dialog.close();
            });
        }

        // 创建场景
        Scene scene = new Scene(root);
        scene.setFill(Color.TRANSPARENT);

        // 加载样式表
        var atlantaCss = getClass().getResource("/ui/resources/atlanta-nord-light.css");
        if (atlantaCss != null) {
            scene.getStylesheets().add(atlantaCss.toExternalForm());
        }
        var dialogCss = getClass().getResource("/ui/resources/components/modern-dialog.css");
        if (dialogCss != null) {
            scene.getStylesheets().add(dialogCss.toExternalForm());
        }

        dialog.setScene(scene);
    }

    private void configureType(DialogType type) {
        String iconText;
        String styleClass;

        switch (type) {
            case SUCCESS -> {
                iconText = ICON_SUCCESS;
                styleClass = "dialog-success";
            }
            case WARNING -> {
                iconText = ICON_WARNING;
                styleClass = "dialog-warning";
            }
            case ERROR -> {
                iconText = ICON_ERROR;
                styleClass = "dialog-error";
            }
            case CONFIRM -> {
                iconText = ICON_CONFIRM;
                styleClass = "dialog-confirm";
            }
            default -> { // INFO
                iconText = ICON_INFO;
                styleClass = "dialog-info";
            }
        }

        iconLabel.setText(iconText);
        iconLabel.getStyleClass().add(styleClass);
        root.getStyleClass().add(styleClass);
    }

    private void showAndWait() {
        dialog.showAndWait();
    }

    // ========== 便捷静态方法（兼容旧 API）==========

    /**
     * 显示信息弹窗
     */
    public static void showInfo(Stage owner, String title, String message) {
        builder().owner(owner).type(DialogType.INFO).title(title).message(message).show();
    }

    /**
     * 显示大字体信息弹窗
     */
    public static void showInfoLarge(Stage owner, String title, String message) {
        builder().owner(owner).type(DialogType.INFO).title(title).message(message).largeText(true).show();
    }

    /**
     * 显示成功弹窗
     */
    public static void showSuccess(Stage owner, String title, String message) {
        builder().owner(owner).type(DialogType.SUCCESS).title(title).message(message).show();
    }

    /**
     * 显示警告弹窗
     */
    public static void showWarning(Stage owner, String title, String message) {
        builder().owner(owner).type(DialogType.WARNING).title(title).message(message).show();
    }

    /**
     * 显示错误弹窗
     */
    public static void showError(Stage owner, String title, String message) {
        builder().owner(owner).type(DialogType.ERROR).title(title).message(message).show();
    }

    /**
     * 显示确认弹窗
     * @return true 表示用户点击确认，false 表示取消
     */
    public static boolean showConfirm(Stage owner, String title, String message) {
        return builder().owner(owner).type(DialogType.CONFIRM).title(title).message(message).show();
    }

    /**
     * 显示确认弹窗（带回调）
     */
    public static void showConfirm(Stage owner, String title, String message, 
                                   Runnable onConfirm, Runnable onCancel) {
        builder()
            .owner(owner)
            .type(DialogType.CONFIRM)
            .title(title)
            .message(message)
            .onConfirm(onConfirm)
            .onCancel(onCancel)
            .show();
    }
}
