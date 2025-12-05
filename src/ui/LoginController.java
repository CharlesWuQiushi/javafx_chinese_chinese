package ui;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Cursor;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LoginController implements Initializable {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private Label usernameErrorLabel;
    @FXML private Label passwordErrorLabel;
    @FXML private Button loginButton;
    @FXML private Button backButton;
    @FXML private Label guestLoginLabel;
    @FXML private ProgressIndicator progressIndicator;
    @FXML private VBox rootContainer;

    private final ExecutorService executorService = Executors.newFixedThreadPool(2);

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupEventHandlers();
        guestLoginLabel.setCursor(Cursor.HAND);
        Platform.runLater(() -> {
            rootContainer.getStyleClass().add("filled");
        });
    }

    private void setupEventHandlers() {
        loginButton.setOnAction(e -> handleLogin());
        backButton.setOnAction(e -> handleBack());
        guestLoginLabel.setOnMouseClicked(e -> handleGuestLogin());
    }

    private void handleLogin() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        if (username.isEmpty()) {
            showError(usernameErrorLabel, "请输入用户名");
            return;
        }
        if (password.isEmpty()) {
            showError(passwordErrorLabel, "请输入密码");
            return;
        }

        disableUI(true);
        Task<LoginResult> loginTask = createLoginTask();
        loginTask.setOnSucceeded(event -> {
            LoginResult result = loginTask.getValue();
            Platform.runLater(() -> handleLoginResult(result));
        });
        loginTask.setOnFailed(event -> {
            Platform.runLater(() -> {
                showErrorAlert("登录过程中发生错误");
                disableUI(false);
            });
        });
        executorService.submit(loginTask);
    }

    private Task<LoginResult> createLoginTask() {
        return new Task<>() {
            @Override
            protected LoginResult call() throws Exception {
                Thread.sleep(1200); // 模拟网络延迟

                String username = usernameField.getText().trim();
                String password = passwordField.getText();

                // =============== 模拟登录验证 ===============
                // 成功条件：用户名=admin 且 密码=123456789
                if ("admin".equals(username) && "123456789".equals(password)) {
                    return new LoginResult(true, "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9..."); // 模拟 token
                }
                return new LoginResult(false, "用户名或密码错误");
            }
        };
    }

    private void handleLoginResult(LoginResult result) {
        if (result.isSuccess()) {
            // 登录成功 → 跳转到游戏模式选择界面（未来实现）
            showInfoAlert("登录成功，正在进入游戏...");
            PauseTransition pause = new PauseTransition(Duration.seconds(1.5));
            pause.setOnFinished(e -> {
                // TODO: 打开 GameModeSelection 界面
                handleBack(); // 临时：先返回
            });
            pause.play();
        } else {
            // 登录失败 → 弹窗（1秒后自动消失）
            showErrorAlert(result.getMessage());
            PauseTransition pause = new PauseTransition(Duration.seconds(1));
            pause.setOnFinished(e -> {
                Alert alert = (Alert) e.getSource();
                if (alert.isShowing()) alert.hide();
                disableUI(false);
            });
            pause.play();
        }
    }

    private void handleGuestLogin() {
        // TODO: 游客登录逻辑（直接进入游戏）
        showInfoAlert("游客模式暂未开放");
    }

    private void handleBack() {
        Stage stage = (Stage) rootContainer.getScene().getWindow();
        stage.close();
    }

    private void showError(Label label, String message) {
        label.setText(message);
        label.setVisible(true);
        label.setManaged(true);
    }

    private void showErrorAlert(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("登录失败");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(rootContainer.getScene().getWindow());
        alert.show();
    }

    private void showInfoAlert(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("登录成功");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(rootContainer.getScene().getWindow());
        alert.show();
    }

    private void disableUI(boolean disable) {
        usernameField.setDisable(disable);
        passwordField.setDisable(disable);
        loginButton.setDisable(disable);
        backButton.setDisable(disable);
        progressIndicator.setVisible(disable);
        progressIndicator.setManaged(disable);
    }

    // =============== 内部类 ===============
    private static class LoginResult {
        private final boolean success;
        private final String tokenOrMessage;

        public LoginResult(boolean success, String tokenOrMessage) {
            this.success = success;
            this.tokenOrMessage = tokenOrMessage;
        }

        public boolean isSuccess() { return success; }
        public String getMessage() { return tokenOrMessage; }
    }
}