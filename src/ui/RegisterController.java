package ui;

import client.HttpsClient;
import client.ServerConfig;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RegisterController implements Initializable {

    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;
    @FXML private PasswordField confirmPasswordField;
    @FXML private Label usernameErrorLabel;
    @FXML private Label passwordErrorLabel;
    @FXML private Label confirmPasswordErrorLabel;
    @FXML private Button registerButton;
    @FXML private Button backButton;
    @FXML private ProgressIndicator progressIndicator;
    @FXML private VBox rootContainer;

    private static final int MIN_USERNAME_LENGTH = 6;  // 改为 6
    private static final int MIN_PASSWORD_LENGTH = 9;  // 改为 9
    private final ExecutorService executorService = Executors.newFixedThreadPool(2);

    private static final java.util.regex.Pattern USERNAME_PATTERN = 
        java.util.regex.Pattern.compile("^[a-zA-Z0-9_]+$");

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupEventHandlers();
        setupValidationListeners();
        Platform.runLater(() -> {
            if (rootContainer != null) {
                rootContainer.getStyleClass().add("filled");
            }
        });
    }

    private void setupEventHandlers() {
        if (registerButton != null) registerButton.setOnAction(e -> handleRegister());
        if (backButton != null) backButton.setOnAction(e -> handleBack());
    }

    private void setupValidationListeners() {
        // 用户名实时验证
        if (usernameField != null) {
            usernameField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(usernameErrorLabel);
                } else if (newVal.length() < MIN_USERNAME_LENGTH) {
                    showError(usernameErrorLabel, "用户名至少需要 " + MIN_USERNAME_LENGTH + " 个字符");
                } else if (!USERNAME_PATTERN.matcher(newVal).matches()) {
                    showError(usernameErrorLabel, "用户名只能包含字母、数字和下划线");
                } else {
                    hideError(usernameErrorLabel);
                }
            });
        }
        
        // 密码实时验证
        if (passwordField != null) {
            passwordField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(passwordErrorLabel);
                } else if (newVal.length() < MIN_PASSWORD_LENGTH) {
                    showError(passwordErrorLabel, "密码至少需要 " + MIN_PASSWORD_LENGTH + " 个字符");
                } else {
                    hideError(passwordErrorLabel);
                }
                // 同时检查确认密码是否匹配
                validateConfirmPassword();
            });
        }
        
        // 确认密码实时验证
        if (confirmPasswordField != null) {
            confirmPasswordField.textProperty().addListener((o, oldVal, newVal) -> {
                validateConfirmPassword();
            });
        }
    }
    
    private void validateConfirmPassword() {
        if (confirmPasswordField == null) return;
        String password = passwordField.getText();
        String confirm = confirmPasswordField.getText();
        
        if (confirm.isEmpty()) {
            hideError(confirmPasswordErrorLabel);
        } else if (!password.equals(confirm)) {
            showError(confirmPasswordErrorLabel, "两次输入的密码不一致");
        } else {
            hideError(confirmPasswordErrorLabel);
        }
    }

    private void handleRegister() {
        if (!performLocalValidation()) {
            return;
        }

        disableUI(true);
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        Task<RegistrationResult> task = createRegistrationTask(username, password);

        task.setOnSucceeded(e -> {
            RegistrationResult result = task.getValue();
            Platform.runLater(() -> handleRegistrationResult(result));
        });

        task.setOnFailed(e -> {
            Platform.runLater(() -> {
                disableUI(false);
                showErrorAlert("注册过程中发生错误: " + e.getSource().getException().getMessage());
            });
        });

        executorService.submit(task);
    }

    private boolean performLocalValidation() {
        boolean valid = true;
        String username = usernameField.getText().trim();
        String password = passwordField.getText();
        String confirm = confirmPasswordField.getText();

        // 验证用户名
        if (username.isEmpty()) {
            showError(usernameErrorLabel, "用户名不能为空");
            valid = false;
        } else if (username.length() < MIN_USERNAME_LENGTH) {
            showError(usernameErrorLabel, "用户名至少需要 " + MIN_USERNAME_LENGTH + " 个字符");
            valid = false;
        } else if (!USERNAME_PATTERN.matcher(username).matches()) {
            showError(usernameErrorLabel, "用户名只能包含字母、数字和下划线");
            valid = false;
        }

        // 验证密码
        if (password.isEmpty()) {
            showError(passwordErrorLabel, "密码不能为空");
            valid = false;
        } else if (password.length() < MIN_PASSWORD_LENGTH) {
            showError(passwordErrorLabel, "密码至少需要 " + MIN_PASSWORD_LENGTH + " 个字符");
            valid = false;
        }

        // 验证确认密码
        if (confirm.isEmpty()) {
            showError(confirmPasswordErrorLabel, "请确认密码");
            valid = false;
        } else if (!password.equals(confirm)) {
            showError(confirmPasswordErrorLabel, "两次输入的密码不一致");
            valid = false;
        }

        return valid;
    }

    private Task<RegistrationResult> createRegistrationTask(String username, String password) {
        return new Task<>() {
            @Override
            protected RegistrationResult call() throws Exception {
                HttpsClient client = new HttpsClient(ServerConfig.getHost(), ServerConfig.getHttpsPort());
                var result = client.register(username, password);

                if (result instanceof HttpsClient.RegisterResult.Success success) {
                    return new RegistrationResult(true, success.message());
                } else if (result instanceof HttpsClient.RegisterResult.Failure failure) {
                    return new RegistrationResult(false, failure.error());
                } else {
                    return new RegistrationResult(false, "未知错误");
                }
            }
        };
    }

    private void handleRegistrationResult(RegistrationResult result) {
        disableUI(false);
        if (result.success) {
            ModernDialog.showInfo(Main.getPrimaryStage(), "注册成功", 
                "用户 " + usernameField.getText() + " 注册成功！\n即将返回登录界面...");
            
            javafx.animation.PauseTransition delay = new javafx.animation.PauseTransition(
                javafx.util.Duration.seconds(1.5));
            delay.setOnFinished(event -> {
                Main.switchScene("/ui/resources/login.fxml", "用户登录");
            });
            delay.play();
            
        } else {
            showErrorAlert("注册失败: " + result.message);
        }
    }

    private void handleBack() {
        Main.showWelcome();
    }

    private void showError(Label fieldErrorLabel, String message) {
        if (fieldErrorLabel != null) {
            fieldErrorLabel.setText(message);
            fieldErrorLabel.setVisible(true);
            fieldErrorLabel.setManaged(true);
        }
    }

    private void hideError(Label fieldErrorLabel) {
        if (fieldErrorLabel != null) {
            fieldErrorLabel.setVisible(false);
            fieldErrorLabel.setManaged(false);
        }
    }

    private void showErrorAlert(String message) {
        ModernDialog.showError(Main.getPrimaryStage(), "注册失败", message);
    }

    private void disableUI(boolean disable) {
        if (usernameField != null) usernameField.setDisable(disable);
        if (passwordField != null) passwordField.setDisable(disable);
        if (confirmPasswordField != null) confirmPasswordField.setDisable(disable);
        if (registerButton != null) registerButton.setDisable(disable);
        if (backButton != null) backButton.setDisable(disable);
        if (progressIndicator != null) {
            progressIndicator.setVisible(disable);
            progressIndicator.setManaged(disable);
        }
    }

    private record RegistrationResult(boolean success, String message) {}
}