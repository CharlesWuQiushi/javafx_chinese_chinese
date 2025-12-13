package ui;

import client.ClientUser;
import client.HttpsClient;
import client.ServerConfig;
import client.TcpClient;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.Cursor;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Deprecated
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
        if (guestLoginLabel != null) {
            guestLoginLabel.setCursor(Cursor.HAND);
        }
        Platform.runLater(() -> {
            if (rootContainer != null) {
                rootContainer.getStyleClass().add("filled");
            }
        });
    }

    private void setupEventHandlers() {
        if (loginButton != null) loginButton.setOnAction(e -> handleLogin());
        if (backButton != null) backButton.setOnAction(e -> handleBack());
        if (guestLoginLabel != null) guestLoginLabel.setOnMouseClicked(e -> handleGuestLogin());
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
        Task<LoginResult> loginTask = createLoginTask(username, password);
        
        loginTask.setOnSucceeded(event -> {
            LoginResult result = loginTask.getValue();
            Platform.runLater(() -> handleLoginResult(result, username));
        });
        
        loginTask.setOnFailed(event -> {
            Platform.runLater(() -> {
                disableUI(false);
                showErrorAlert("登录过程中发生错误: " + event.getSource().getException().getMessage());
            });
        });
        
        executorService.submit(loginTask);
    }

    private Task<LoginResult> createLoginTask(String username, String password) {
        return new Task<>() {
            @Override
            protected LoginResult call() throws Exception {
                HttpsClient httpsClient = Main.getHttpsClient();
                var result = httpsClient.login(username, password);
                
                if (result instanceof HttpsClient.LoginResult.Success success) {
                    return new LoginResult(true, success.token (), success.userId());
                } else if (result instanceof HttpsClient.LoginResult.Failure failure) {
                    return new LoginResult(false, failure.error(), null);
                } else {
                    return new LoginResult(false, "未知错误", null);
                }
            }
        };
    }

    private void handleLoginResult(LoginResult result, String username) {
        if (result.isSuccess()) {
            java.util.UUID uuid = null;
            try {
                uuid = java.util.UUID.fromString(result.userId);
            } catch (Exception e) {
                System.err.println("Invalid UUID format: " + result.userId);
            }

            String token = result.token();
            ClientUser user = new ClientUser(uuid, username, token);
            Main.setCurrentUser(user);

            try {
                ClientEventListener listener = ClientEventListener.getInstance();
                TcpClient tcpClient = new TcpClient(ServerConfig.getHost(), ServerConfig.getTcpPort(), listener);
                listener.setTcpClient(tcpClient);
                tcpClient.connect(token);
                Main.setTcpClient(tcpClient);
            } catch (Exception e) {
                showErrorAlert("登录成功；连接游戏服务器失败：" + e.getMessage());
                disableUI(false);
                return;
            }

            shutdownExecutor();
            Main.switchTo(Main.AppScene.GAME_LOBBY);
        } else {
            disableUI(false);
            showErrorAlert("登录失败: " + result.message);
        }
    }

    private void handleGuestLogin() {
        // TODO: 游客模式。
        showInfoAlert("游客模式暂未开放");
    }

    private void handleBack() {
        shutdownExecutor();
        Main.switchTo(Main.AppScene.WELCOME);
    }

    /**
     * 关闭线程池，防止资源泄露
     */
    private void shutdownExecutor() {
        executorService.shutdownNow();
    }

    private void showError(Label label, String message) {
        if (label != null) {
            label.setText(message);
            label.setVisible(true);
            label.setManaged(true);
        }
    }

    private void showErrorAlert(String message) {
        ModernDialog.showError(Main.getPrimaryStage(), "登录失败", message);
    }

    private void showInfoAlert(String message) {
        ModernDialog.showInfo(Main.getPrimaryStage(), "提示", message);
    }

    private void disableUI(boolean disable) {
        if (usernameField != null) usernameField.setDisable(disable);
        if (passwordField != null) passwordField.setDisable(disable);
        if (loginButton != null) loginButton.setDisable(disable);
        if (backButton != null) backButton.setDisable(disable);
        if (progressIndicator != null) {
            progressIndicator.setVisible(disable);
            progressIndicator.setManaged(disable);
        }
    }

    private record LoginResult(boolean success, String message, String userId) {
        public boolean isSuccess() { return success; }
        public String token() { return message; }
    }
}