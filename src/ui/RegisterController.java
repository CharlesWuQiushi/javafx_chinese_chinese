package ui;

import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public class RegisterController implements Initializable {

    // FXML 绑定字段
    @FXML
    private TextField usernameField;
    @FXML
    private PasswordField passwordField;
    @FXML
    private PasswordField confirmPasswordField;
    @FXML
    private Label usernameErrorLabel;
    @FXML
    private Label passwordErrorLabel;
    @FXML
    private Label confirmPasswordErrorLabel;
    @FXML
    private Button registerButton;
    @FXML
    private Button backButton;
    @FXML
    private ProgressIndicator progressIndicator;
    @FXML
    private VBox rootContainer;

    private static final int MIN_USERNAME_LENGTH = 6;
    private static final int MIN_PASSWORD_LENGTH = 9;
    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");
    private final ExecutorService executorService = Executors.newFixedThreadPool(2);

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupEventHandlers();
        setupValidationListeners();
        Platform.runLater(() -> {
            rootContainer.getStyleClass().add("filled");
        });
    }

    /**
     * 设置事件处理器
     */
    private void setupEventHandlers() {
        registerButton.setOnAction(e -> handleRegister());
        backButton.setOnAction(e -> handleBack());
    }

    /**
     * 设置输入验证监听器
     */
    private void setupValidationListeners() {
        usernameField.textProperty().addListener((obs, o, n) -> {
            if (!n.isEmpty()) {
                validateUsername(n);
            } else {
                hideError(usernameErrorLabel);
            }
        });

        passwordField.textProperty().addListener((obs, o, n) -> {
            if (!n.isEmpty()) {
                validatePassword(n);
            } else {
                hideError(passwordErrorLabel);
            }
        });

        confirmPasswordField.textProperty().addListener((obs, o, n) -> {
            if (!n.isEmpty()) {
                validateConfirmPassword(n);
            } else {
                hideError(confirmPasswordErrorLabel);
            }
        });
    }

    /**
     * 验证用户名
     */
    private void validateUsername(String username) {
        if (username.length() < MIN_USERNAME_LENGTH) {
            showError(usernameErrorLabel, "用户名至少需要" + MIN_USERNAME_LENGTH + "个字符");
        } else if (!USERNAME_PATTERN.matcher(username).matches()) {
            showError(usernameErrorLabel, "用户名只能包含字母、数字和下划线");
        } else {
            hideError(usernameErrorLabel);
        }
    }

    /**
     * 验证密码
     */
    private void validatePassword(String password) {
        if (password.length() < MIN_PASSWORD_LENGTH) {
            showError(passwordErrorLabel, "密码至少需要" + MIN_PASSWORD_LENGTH + "个字符");
        } else {
            hideError(passwordErrorLabel);
        }
    }

    /**
     * 验证确认密码
     */
    private void validateConfirmPassword(String confirmPassword) {
        String password = passwordField.getText();
        if (!password.equals(confirmPassword)) {
            showError(confirmPasswordErrorLabel, "两次输入的密码不一致");
        } else {
            hideError(confirmPasswordErrorLabel);
        }
    }

    /**
     * 处理注册逻辑
     */
    private void handleRegister() {
        // 1. 本地验证
        if (!performLocalValidation()) {
            return;
        }

        // 2. 禁用UI并显示加载指示器
        disableUI(true);

        // 3. 执行异步注册任务
        Task<RegistrationResult> registrationTask = createRegistrationTask();
        registrationTask.setOnSucceeded(event -> {
            RegistrationResult result = registrationTask.getValue();
            Platform.runLater(() -> handleRegistrationResult(result));
        });
        registrationTask.setOnFailed(event -> {
            Platform.runLater(() -> {
                showErrorAlert("注册过程中发生错误，请稍后重试");
                disableUI(false);
            });
        });

        executorService.submit(registrationTask);
    }

    /**
     * 执行本地验证
     * @return 验证是否通过
     */
    private boolean performLocalValidation() {
        String username = usernameField.getText().trim();
        String password = passwordField.getText();
        String confirmPassword = confirmPasswordField.getText();
        boolean isValid = true;

        // 验证用户名
        if (username.isEmpty()) {
            showError(usernameErrorLabel, "用户名不能为空");
            isValid = false;
        } else if (username.length() < MIN_USERNAME_LENGTH) {
            showError(usernameErrorLabel, "用户名至少需要" + MIN_USERNAME_LENGTH + "个字符");
            isValid = false;
        } else if (!USERNAME_PATTERN.matcher(username).matches()) {
            showError(usernameErrorLabel, "用户名只能包含字母、数字和下划线");
            isValid = false;
        }

        // 验证密码
        if (password.isEmpty()) {
            showError(passwordErrorLabel, "密码不能为空");
            isValid = false;
        } else if (password.length() < MIN_PASSWORD_LENGTH) {
            showError(passwordErrorLabel, "密码至少需要" + MIN_PASSWORD_LENGTH + "个字符");
            isValid = false;
        }

        // 验证确认密码
        if (confirmPassword.isEmpty()) {
            showError(confirmPasswordErrorLabel, "请确认密码");
            isValid = false;
        } else if (!password.equals(confirmPassword)) {
            showError(confirmPasswordErrorLabel, "两次输入的密码不一致");
            isValid = false;
        }

        return isValid;
    }

    /**
     * 创建注册任务
     * @return 注册任务
     */
    /**
     * 创建注册任务（模拟服务器响应）
     * @return 注册任务
     */
    private Task<RegistrationResult> createRegistrationTask() {
        return new Task<>() {
            @Override
            protected RegistrationResult call() throws Exception {
                Thread.sleep(1500); // 模拟网络延迟

                String username = usernameField.getText().trim();

                // 模拟用户已存在的场景
                if ("exists".equalsIgnoreCase(username) ||
                        "admin".equalsIgnoreCase(username) ||
                        "user123".equalsIgnoreCase(username)) {
                    return new RegistrationResult(false, "用户已存在！");
                }

                // 其他情况模拟成功
                return new RegistrationResult(true, "注册成功");
            }
        };
    }

    /**
     * 处理注册结果
     * @param result 注册结果
     */
    private void handleRegistrationResult(RegistrationResult result) {
        if (result.isSuccess()) {
            // 注册成功
            String username = usernameField.getText().trim();
            showInfoAlert("用户 " + username + " 注册成功");

            // 3秒后自动返回欢迎界面
            PauseTransition pause = new PauseTransition(Duration.seconds(3));
            pause.setOnFinished(e -> handleBack());
            pause.play();
        } else {
            // 注册失败
            showErrorAlert(result.getMessage());
            disableUI(false);
        }
    }

    /**
     * 处理返回逻辑 - 关闭注册窗口
     */
    private void handleBack() {
        Stage stage = (Stage) rootContainer.getScene().getWindow();
        stage.close();
    }

    /**
     * 显示错误消息到标签
     * @param fieldErrorLabel 错误标签
     * @param message 错误消息
     */
    private void showError(Label fieldErrorLabel, String message) {
        fieldErrorLabel.setText(message);
        fieldErrorLabel.setVisible(true);
        fieldErrorLabel.setManaged(true);
    }

    /**
     * 隐藏错误消息
     * @param fieldErrorLabel 错误标签
     */
    private void hideError(Label fieldErrorLabel) {
        fieldErrorLabel.setVisible(false);
        fieldErrorLabel.setManaged(false);
    }

    /**
     * 显示错误提示框
     * @param message 错误消息
     */
    private void showErrorAlert(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("注册错误");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(rootContainer.getScene().getWindow());
        alert.showAndWait();
    }

    /**
     * 显示成功提示框
     * @param message 成功消息
     */
    private void showInfoAlert(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION);
        alert.setTitle("注册成功");
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.initOwner(rootContainer.getScene().getWindow());
        alert.show();
    }

    /**
     * 启用/禁用UI
     * @param disable 是否禁用
     */
    private void disableUI(boolean disable) {
        usernameField.setDisable(disable);
        passwordField.setDisable(disable);
        confirmPasswordField.setDisable(disable);
        registerButton.setDisable(disable);
        backButton.setDisable(disable);
        progressIndicator.setVisible(disable);
        progressIndicator.setManaged(disable);
    }

    /**
     * 注册结果内部类
     */
    private static class RegistrationResult {
        private final boolean success;
        private final String message;

        public RegistrationResult(boolean success, String message) {
            this.success = success;
            this.message = message;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMessage() {
            return message;
        }
    }
}