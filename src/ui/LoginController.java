package ui;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public class LoginController {
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;

    @FXML
    private void handleLogin() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        // 实际应用中应与数据库存储的用户信息比对
        if (username.isEmpty() || password.isEmpty()) {
            showAlert("错误", "请输入用户名和密码");
            return;
        }

        // 简单验证要改
        if (username.length() >= 3 && password.length() >= 6) {
            // 登录成功，进入棋盘界面
            Main.switchScene("/ui/resources/Chessboard.fxml", "中国象棋");
        } else {
            showAlert("错误", "用户名或密码不正确");
        }
    }


    @FXML
    private void handleBack() {
        Main.switchScene("/ui/resources/welcome.fxml", "中国象棋 - 欢迎");
    }

    private void showAlert(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(title);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
