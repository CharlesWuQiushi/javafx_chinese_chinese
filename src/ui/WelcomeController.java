package ui;

import javafx.fxml.FXML;
import javafx.scene.control.Button;

public class WelcomeController {
    @FXML private Button loginBtn;
    @FXML private Button registerBtn;

    @FXML
    public void initialize() {
        loginBtn.setOnAction(e -> Main.switchScene("/ui/resources/login.fxml", "用户登录"));
        registerBtn.setOnAction(e -> Main.switchScene("/ui/resources/register.fxml", "用户注册"));
    }
}
