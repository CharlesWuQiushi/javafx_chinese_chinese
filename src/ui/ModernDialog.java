package ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

/**
 * 现代化弹窗组件
 */
public class ModernDialog {
    
    private static final String DIALOG_STYLE = """
        -fx-background-color: rgba(255, 255, 255, 0.95);
        -fx-background-radius: 16;
        -fx-border-radius: 16;
        -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.3), 20, 0, 0, 5);
        """;
    
    private static final String TITLE_STYLE = """
        -fx-font-size: 20px;
        -fx-font-weight: bold;
        -fx-text-fill: #2c3e50;
        """;
    
    private static final String MESSAGE_STYLE = """
        -fx-font-size: 14px;
        -fx-text-fill: #555555;
        -fx-wrap-text: true;
        """;
    
    private static final String MESSAGE_LARGE_STYLE = """
        -fx-font-size: 18px;
        -fx-text-fill: #555555;
        -fx-wrap-text: true;
        """;
    
    private static final String PRIMARY_BUTTON_STYLE = """
        -fx-background-color: linear-gradient(to bottom, #4a90d9, #3a7dc0);
        -fx-text-fill: white;
        -fx-font-size: 14px;
        -fx-font-weight: bold;
        -fx-padding: 10 30;
        -fx-background-radius: 8;
        -fx-cursor: hand;
        """;
    
    private static final String SECONDARY_BUTTON_STYLE = """
        -fx-background-color: #e0e0e0;
        -fx-text-fill: #333333;
        -fx-font-size: 14px;
        -fx-padding: 10 30;
        -fx-background-radius: 8;
        -fx-cursor: hand;
        """;
    
    /**
     * 显示信息弹窗
     */
    public static void showInfo(Stage owner, String title, String message) {
        showDialog(owner, title, message, false, false);
    }
    
    /**
     * 显示大字体信息弹窗
     */
    public static void showInfoLarge(Stage owner, String title, String message) {
        showDialog(owner, title, message, false, true);
    }
    
    /**
     * 显示错误弹窗
     */
    public static void showError(Stage owner, String title, String message) {
        showDialog(owner, title, message, false, false);
    }
    
    /**
     * 显示确认弹窗
     * @return true 表示用户点击确认，false 表示取消
     */
    public static boolean showConfirm(Stage owner, String title, String message) {
        return showConfirmDialog(owner, title, message);
    }
    
    private static void showDialog(Stage owner, String title, String message, boolean isError, boolean isLarge) {
        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.initOwner(owner);
        dialog.initStyle(StageStyle.TRANSPARENT);
        
        VBox content = new VBox(15);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(30, 40, 30, 40));
        content.setStyle(DIALOG_STYLE);
        content.setMinWidth(350);
        content.setMaxWidth(500);
        
        Label titleLabel = new Label(title);
        titleLabel.setStyle(TITLE_STYLE);
        if (isError) {
            titleLabel.setStyle(TITLE_STYLE + "-fx-text-fill: #e74c3c;");
        }
        
        Label messageLabel = new Label(message);
        messageLabel.setStyle(isLarge ? MESSAGE_LARGE_STYLE : MESSAGE_STYLE);
        messageLabel.setWrapText(true);
        
        Button okButton = new Button("确定");
        okButton.setStyle(PRIMARY_BUTTON_STYLE);
        okButton.setOnAction(e -> dialog.close());
        
        content.getChildren().addAll(titleLabel, messageLabel, okButton);
        
        Scene scene = new Scene(content);
        scene.setFill(Color.TRANSPARENT);
        dialog.setScene(scene);
        dialog.showAndWait();
    }
    
    private static boolean showConfirmDialog(Stage owner, String title, String message) {
        Stage dialog = new Stage();
        dialog.initModality(Modality.APPLICATION_MODAL);
        dialog.initOwner(owner);
        dialog.initStyle(StageStyle.TRANSPARENT);
        
        final boolean[] result = {false};
        
        VBox content = new VBox(15);
        content.setAlignment(Pos.CENTER);
        content.setPadding(new Insets(30, 40, 30, 40));
        content.setStyle(DIALOG_STYLE);
        content.setMinWidth(350);
        content.setMaxWidth(500);
        
        Label titleLabel = new Label(title);
        titleLabel.setStyle(TITLE_STYLE);
        
        Label messageLabel = new Label(message);
        messageLabel.setStyle(MESSAGE_STYLE);
        messageLabel.setWrapText(true);
        
        Button confirmButton = new Button("确定");
        confirmButton.setStyle(PRIMARY_BUTTON_STYLE);
        confirmButton.setOnAction(e -> {
            result[0] = true;
            dialog.close();
        });
        
        Button cancelButton = new Button("取消");
        cancelButton.setStyle(SECONDARY_BUTTON_STYLE);
        cancelButton.setOnAction(e -> dialog.close());
        
        HBox buttons = new HBox(15, cancelButton, confirmButton);
        buttons.setAlignment(Pos.CENTER);
        
        content.getChildren().addAll(titleLabel, messageLabel, buttons);
        
        Scene scene = new Scene(content);
        scene.setFill(Color.TRANSPARENT);
        dialog.setScene(scene);
        dialog.showAndWait();
        
        return result[0];
    }
}