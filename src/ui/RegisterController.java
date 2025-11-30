package ui;

import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import server.User;

public class RegisterController {
    @FXML private TextField usernameField;
    @FXML private TextField nicknameField;
    @FXML private PasswordField passwordField;
    @FXML private PasswordField confirmField;

    @FXML
    private void handleRegister() {
        String username = usernameField.getText().trim();
        String nickname = nicknameField.getText().trim();
        String password = passwordField.getText();
        String confirm = confirmField.getText();

        // 简单验证
        if (username.isEmpty() || nickname.isEmpty() || password.isEmpty()) {
            showAlert("错误", "请填写完整信息");
            return;
        }

        if (!password.equals(confirm)) {
            showAlert("错误", "两次密码不一致");
            return;
        }

        // 创建用户（实际应用中应保存到数据库）
        new User(username, nickname, password);

        showAlert("成功", "注册成功，请登录");
        Main.switchScene("/ui/resources/login.fxml", "用户登录");
    }

    @FXML
    private void handleBack() {
        Main.switchScene("/ui/resources/welcome.fxml", "中国象棋 - 欢迎");
    }

    private void showAlert(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle(title);
        alert.setContentText(message);
        alert.showAndWait();
    }
}
