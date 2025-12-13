package ui;

import javafx.stage.Stage;
import ui.components.ModernDialogController;

/**
 * 现代化弹窗组件 - 兼容层
 * 
 * <p>委托给 {@link ModernDialogController} 实现，保持旧 API 兼容。
 * 新代码推荐直接使用 {@code ModernDialogController.builder()} 获得更多控制。
 */
public class ModernDialog {
    
    /**
     * 显示信息弹窗
     */
    public static void showInfo(Stage owner, String title, String message) {
        ModernDialogController.showInfo(owner, title, message);
    }
    
    /**
     * 显示大字体信息弹窗
     */
    public static void showInfoLarge(Stage owner, String title, String message) {
        ModernDialogController.showInfoLarge(owner, title, message);
    }
    
    /**
     * 显示错误弹窗
     */
    public static void showError(Stage owner, String title, String message) {
        ModernDialogController.showError(owner, title, message);
    }
    
    /**
     * 显示确认弹窗
     * @return true 表示用户点击确认，false 表示取消
     */
    public static boolean showConfirm(Stage owner, String title, String message) {
        return ModernDialogController.showConfirm(owner, title, message);
    }
}