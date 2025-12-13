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
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import server.User;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 统一欢迎界面控制器
 * 整合登录和注册功能到一个界面
 */
public class WelcomeController implements Initializable {

    // ==================== 标签切换 ====================
    @FXML private Label tabLogin;
    @FXML private Label tabRegister;
    @FXML private StackPane formContainer;

    // ==================== 登录表单 ====================
    @FXML private VBox loginForm;
    @FXML private TextField loginUsernameField;
    @FXML private PasswordField loginPasswordField;
    @FXML private Label loginUsernameError;
    @FXML private Label loginPasswordError;
    @FXML private Button loginButton;
    @FXML private Hyperlink guestLoginLabel;

    // ==================== 注册表单 ====================
    @FXML private VBox registerForm;
    @FXML private TextField regUsernameField;
    @FXML private PasswordField regPasswordField;
    @FXML private PasswordField regConfirmField;
    @FXML private Label regUsernameError;
    @FXML private Label regPasswordError;
    @FXML private Label regConfirmError;
    @FXML private Button registerButton;

    // ==================== 共用 ====================
    @FXML private ProgressIndicator progressIndicator;

    private final ExecutorService executorService = Executors.newFixedThreadPool(2);
    
    // 当前显示的是登录还是注册
    private boolean isLoginMode = true;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupTabStyles();
        setupValidationListeners();
        
        if (guestLoginLabel != null) {
            guestLoginLabel.setCursor(Cursor.HAND);
        }

        // 初始状态：默认显示登录
        updateTabVisualState();
    }

    private void setupTabStyles() {
        if (tabLogin != null) tabLogin.setCursor(Cursor.HAND);
        if (tabRegister != null) tabRegister.setCursor(Cursor.HAND);
    }

    private void updateTabVisualState() {
        if (tabLogin == null || tabRegister == null) return;

        // 不依赖额外 CSS：用 underline + disable 来表达当前 tab
        tabLogin.setUnderline(isLoginMode);
        tabRegister.setUnderline(!isLoginMode);

        // 允许用户点击另一个 tab；当前 tab 置灰（也避免重复触发）
        tabLogin.setDisable(isLoginMode);
        tabRegister.setDisable(!isLoginMode);
    }

    // ==================== 标签切换 ====================

    @FXML
    private void onTabLogin() {
        if (isLoginMode) return;
        isLoginMode = true;

        updateTabVisualState();
        
        // 切换表单显示
        loginForm.setVisible(true);
        loginForm.setManaged(true);
        registerForm.setVisible(false);
        registerForm.setManaged(false);
        
        // 清除注册表单的错误
        clearRegisterErrors();
    }

    @FXML
    private void onTabRegister() {
        if (!isLoginMode) return;
        isLoginMode = false;

        updateTabVisualState();
        
        // 切换表单显示
        registerForm.setVisible(true);
        registerForm.setManaged(true);
        loginForm.setVisible(false);
        loginForm.setManaged(false);
        
        // 清除登录表单的错误
        clearLoginErrors();
    }

    // ==================== 登录逻辑 ====================

    @FXML
    private void onLogin() {
        String username = loginUsernameField.getText().trim();
        String password = loginPasswordField.getText();

        // 基本验证
        boolean valid = true;
        if (username.isEmpty()) {
            showError(loginUsernameError, "请输入用户名");
            valid = false;
        } else {
            hideError(loginUsernameError);
        }
        
        if (password.isEmpty()) {
            showError(loginPasswordError, "请输入密码");
            valid = false;
        } else {
            hideError(loginPasswordError);
        }

        if (!valid) return;

        setUIEnabled(false);
        
        Task<LoginResult> loginTask = new Task<>() {
            @Override
            protected LoginResult call() {
                HttpsClient httpsClient = Main.getHttpsClient();
                var result = httpsClient.login(username, password);
                
                if (result instanceof HttpsClient.LoginResult.Success s) {
                    return new LoginResult(true, s.token(), s.userId());
                } else if (result instanceof HttpsClient.LoginResult.Failure f) {
                    return new LoginResult(false, f.error(), null);
                } else {
                    return new LoginResult(false, "未知错误", null);
                }
            }
        };

        loginTask.setOnSucceeded(event -> {
            LoginResult result = loginTask.getValue();
            Platform.runLater(() -> handleLoginResult(result, username));
        });

        loginTask.setOnFailed(event -> {
            Platform.runLater(() -> {
                setUIEnabled(true);
                ModernDialog.showError(Main.getPrimaryStage(), "登录失败", 
                    "登录过程中发生错误: " + event.getSource().getException().getMessage());
            });
        });

        executorService.submit(loginTask);
    }

    private void handleLoginResult(LoginResult result, String username) {
        if (result.success) {
            java.util.UUID uuid = null;
            try {
                uuid = java.util.UUID.fromString(result.userId);
            } catch (Exception e) {
                System.err.println("Invalid UUID format: " + result.userId);
            }

            String token = result.token;
            ClientUser user = new ClientUser(uuid, username, token);
            Main.setCurrentUser(user);

            try {
                ClientEventListener listener = ClientEventListener.getInstance();
                TcpClient tcpClient = new TcpClient(ServerConfig.getHost(), ServerConfig.getTcpPort(), listener);
                listener.setTcpClient(tcpClient);
                tcpClient.connect(token);
                Main.setTcpClient(tcpClient);
            } catch (Exception e) {
                ModernDialog.showError(Main.getPrimaryStage(), "连接失败", 
                    "登录成功，但连接游戏服务器失败：" + e.getMessage());
                setUIEnabled(true);
                return;
            }

            shutdownExecutor();
            Main.switchTo(Main.AppScene.GAME_LOBBY);
        } else {
            setUIEnabled(true);
            ModernDialog.showError(Main.getPrimaryStage(), "登录失败", result.message());
        }
    }

    @FXML
    private void onGuestLogin() {
        ModernDialog.showInfo(Main.getPrimaryStage(), "提示", "游客模式暂未开放");
    }

    // ==================== 注册逻辑 ====================

    @FXML
    private void onRegister() {
        String username = regUsernameField.getText().trim();
        String password = regPasswordField.getText();
        String confirm = regConfirmField.getText();

        // 验证
        boolean valid = true;
        
        var usernameValidation = User.isValidUsername(username);
        if (usernameValidation != User.UsernameValidationResult.VALID) {
            showError(regUsernameError, usernameValidation.prompt);
            valid = false;
        } else {
            hideError(regUsernameError);
        }

        var passwordValidation = User.isValidPassword(password);
        if (passwordValidation != User.PasswordValidationResult.VALID) {
            showError(regPasswordError, passwordValidation.prompt);
            valid = false;
        } else {
            hideError(regPasswordError);
        }

        if (!password.equals(confirm)) {
            showError(regConfirmError, "两次输入的密码不一致");
            valid = false;
        } else {
            hideError(regConfirmError);
        }

        if (!valid) return;

        setUIEnabled(false);

        Task<RegisterResult> registerTask = new Task<>() {
            @Override
            protected RegisterResult call() {
                HttpsClient client = Main.getHttpsClient();
                var result = client.register(username, password);

                if (result instanceof HttpsClient.RegisterResult.Success success) {
                    return new RegisterResult(true, success.message());
                } else if (result instanceof HttpsClient.RegisterResult.Failure failure) {
                    return new RegisterResult(false, failure.error());
                } else {
                    return new RegisterResult(false, "未知错误");
                }
            }
        };

        registerTask.setOnSucceeded(event -> {
            RegisterResult result = registerTask.getValue();
            Platform.runLater(() -> handleRegisterResult(result, username));
        });

        registerTask.setOnFailed(event -> {
            Platform.runLater(() -> {
                setUIEnabled(true);
                ModernDialog.showError(Main.getPrimaryStage(), "注册失败", 
                    "注册过程中发生错误: " + event.getSource().getException().getMessage());
            });
        });

        executorService.submit(registerTask);
    }

    private void handleRegisterResult(RegisterResult result, String username) {
        setUIEnabled(true);
        
        if (result.success) {
            ModernDialog.showInfo(Main.getPrimaryStage(), "注册成功", 
                "用户 " + username + " 注册成功！\n请登录以继续。");
            
            // 自动切换到登录标签并填入用户名
            onTabLogin();
            loginUsernameField.setText(username);
            loginPasswordField.requestFocus();
        } else {
            ModernDialog.showError(Main.getPrimaryStage(), "注册失败", result.message);
        }
    }

    // ==================== 实时验证 ====================

    private void setupValidationListeners() {
        // 注册表单 - 用户名验证
        if (regUsernameField != null) {
            regUsernameField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(regUsernameError);
                    return;
                }
                var validation = User.isValidUsername(newVal);
                if (validation != User.UsernameValidationResult.VALID) {
                    showError(regUsernameError, validation.prompt);
                } else {
                    hideError(regUsernameError);
                }
            });
        }

        // 注册表单 - 密码验证
        if (regPasswordField != null) {
            regPasswordField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(regPasswordError);
                    return;
                }
                var validation = User.isValidPassword(newVal);
                if (validation != User.PasswordValidationResult.VALID) {
                    showError(regPasswordError, validation.prompt);
                } else {
                    hideError(regPasswordError);
                }
                validateConfirmPassword();
            });
        }

        // 注册表单 - 确认密码验证
        if (regConfirmField != null) {
            regConfirmField.textProperty().addListener((o, oldVal, newVal) -> {
                if (newVal.isEmpty()) {
                    hideError(regConfirmError);
                    return;
                }
                validateConfirmPassword();
            });
        }
    }

    private void validateConfirmPassword() {
        if (regConfirmField == null || regPasswordField == null) return;
        String password = regPasswordField.getText();
        String confirm = regConfirmField.getText();

        if (!confirm.isEmpty() && !password.equals(confirm)) {
            showError(regConfirmError, "两次输入的密码不一致");
        } else {
            hideError(regConfirmError);
        }
    }

    // ==================== 测试按钮 ====================

    @FXML
    private void onTestLobby() {
        shutdownExecutor();
        Main.switchTo(Main.AppScene.GAME_LOBBY);
    }

    @FXML
    private void onTestBoard() {
        shutdownExecutor();
        Main.switchTo(Main.AppScene.CHESSBOARD);
    }

    // ==================== 辅助方法 ====================

    private void showError(Label label, String message) {
        if (label == null) return;
        label.setText(message);
        label.setVisible(true);
        label.setManaged(true);
    }

    private void hideError(Label label) {
        if (label == null) return;
        label.setVisible(false);
        label.setManaged(false);
    }

    private void clearLoginErrors() {
        hideError(loginUsernameError);
        hideError(loginPasswordError);
    }

    private void clearRegisterErrors() {
        hideError(regUsernameError);
        hideError(regPasswordError);
        hideError(regConfirmError);
    }

    private void setUIEnabled(boolean enabled) {
        // 登录表单
        if (loginUsernameField != null) loginUsernameField.setDisable(!enabled);
        if (loginPasswordField != null) loginPasswordField.setDisable(!enabled);
        if (loginButton != null) loginButton.setDisable(!enabled);
        
        // 注册表单
        if (regUsernameField != null) regUsernameField.setDisable(!enabled);
        if (regPasswordField != null) regPasswordField.setDisable(!enabled);
        if (regConfirmField != null) regConfirmField.setDisable(!enabled);
        if (registerButton != null) registerButton.setDisable(!enabled);
        
        // 标签
        if (tabLogin != null) tabLogin.setDisable(!enabled);
        if (tabRegister != null) tabRegister.setDisable(!enabled);
        
        // 进度指示器
        if (progressIndicator != null) {
            progressIndicator.setVisible(!enabled);
            progressIndicator.setManaged(!enabled);
        }
    }

    private void shutdownExecutor() {
        executorService.shutdownNow();
    }

    // ==================== 结果记录 ====================

    private record LoginResult(boolean success, String token, String userId) {
        public String message() { return token; } // 失败时 token 存放错误信息
    }

    private record RegisterResult(boolean success, String message) {}
}
