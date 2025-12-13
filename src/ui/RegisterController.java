package ui;

import client.HttpsClient;
import client.ServerConfig;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import server.User;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Deprecated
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

    private final ExecutorService executorService = Executors.newFixedThreadPool(2);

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
        if (usernameField != null) {
            usernameField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(usernameErrorLabel);
                    return;
                }
                var validation = User.isValidUsername(newVal);
                if (validation != User.UsernameValidationResult.VALID) {
                    showError(usernameErrorLabel, validation.prompt);
                } else {
                    hideError(usernameErrorLabel);
                }
            });
        }
    
        if (passwordField != null) {
            passwordField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(passwordErrorLabel);
                    return;
                }
                var validation = User.isValidPassword(newVal);
                if (validation != User.PasswordValidationResult.VALID) {
                    showError(passwordErrorLabel, validation.prompt);
                } else {
                    hideError(passwordErrorLabel);
                }
                validateConfirmPassword();
            });
        }

        if (confirmPasswordField != null) {
            confirmPasswordField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) return;
                validateConfirmPassword();
            });
        }
    }

    private void validateConfirmPassword() {
        if (confirmPasswordField == null) return;
        String password = passwordField.getText();
        String confirm = confirmPasswordField.getText();

        if (!password.equals(confirm) && !confirm.isEmpty()) {
            showError(confirmPasswordErrorLabel, "两次输入的密码不一致");
        } else {
            hideError(confirmPasswordErrorLabel);
        }
    }

    private void handleRegister() {
        if (User.isValidPassword(passwordField.getText()) != User.PasswordValidationResult.VALID ||
            User.isValidUsername(usernameField.getText()) != User.UsernameValidationResult.VALID){
            return;
        }

        setUiAvailablity(false);
        String username = usernameField.getText().trim();
        String password = passwordField.getText();

        Task<RegistrationResult> task = createRegistrationTask(username, password);

        task.setOnSucceeded(e -> {
            RegistrationResult result = task.getValue();
            Platform.runLater(() -> handleRegistrationResult(result));
        });

        task.setOnFailed(e -> {
            Platform.runLater(() -> {
                setUiAvailablity(true);
                showErrorAlert("注册过程中发生错误: " + e.getSource().getException().getMessage());
            });
        });

        executorService.submit(task);
    }

    private Task<RegistrationResult> createRegistrationTask(String username, String password) {
        return new Task<>() {
            @Override
            protected RegistrationResult call() throws Exception {
                HttpsClient client = Main.getHttpsClient();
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
        setUiAvailablity(true);
        if (result.success) {
            ModernDialog.showInfo(Main.getPrimaryStage(), "注册成功", 
                "用户 " + usernameField.getText() + " 注册成功！\n即将返回登录界面...");

            javafx.animation.PauseTransition delay = new javafx.animation.PauseTransition(
                javafx.util.Duration.seconds(1.5));
            delay.setOnFinished(event -> {
                shutdownExecutor();
                Main.switchTo(Main.AppScene.LOGIN);
            });
            delay.play();
        } else {
            showErrorAlert("注册失败: " + result.message);
        }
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

    private void showError(Label fieldErrorLabel, String message) {
        if (fieldErrorLabel == null) return;
        fieldErrorLabel.setText(message);
        fieldErrorLabel.setVisible(true);
        fieldErrorLabel.setManaged(true);
    }

    private void hideError(Label fieldErrorLabel) {
        if (fieldErrorLabel == null) return;
        fieldErrorLabel.setVisible(false);
        fieldErrorLabel.setManaged(false);
    }

    private void showErrorAlert(String message) {
        ModernDialog.showError(Main.getPrimaryStage(), "注册失败", message);
    }

    private void setUiAvailablity(boolean available) {
        if (usernameField != null) usernameField.setDisable(!available);
        if (passwordField != null) passwordField.setDisable(!available);
        if (confirmPasswordField != null) confirmPasswordField.setDisable(!available);
        if (registerButton != null) registerButton.setDisable(!available);
        if (backButton != null) backButton.setDisable(!available);
        if (progressIndicator != null) {
            progressIndicator.setVisible(!available);
            progressIndicator.setManaged(!available);
        }
    }

    private record RegistrationResult(boolean success, String message) {}
}