package ui;

import client.ClientUser;
import client.TcpClient;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.net.URL;

/**
 * 主应用入口 - 管理全局状态和场景切换
 */
public class Main extends Application {

    private static Stage primaryStage;
    private static ClientUser currentUser;
    private static TcpClient tcpClient;

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        // 直接启动欢迎界面（使用 WelcomeUI 的纯 Java 构建方式）
        showWelcome();
    }

    /**
     * 显示欢迎界面（纯 Java 构建，非 FXML）
     */
    public static void showWelcome() {
        WelcomeUI welcomeUI = new WelcomeUI();
        try {
            welcomeUI.start(primaryStage);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * 切换到 FXML 定义的场景
     * @param fxmlPath FXML 文件路径（如 "/ui/resources/login.fxml"）
     * @param title 窗口标题
     */
    public static void switchScene(String fxmlPath, String title) {
        try {
            // 特殊处理：返回欢迎界面
            if (fxmlPath.contains("welcome")) {
                showWelcome();
                return;
            }

            FXMLLoader loader = new FXMLLoader(Main.class.getResource(fxmlPath));
            Parent root = loader.load();

            Scene scene = new Scene(root);

            // 加载对应的 CSS
            String cssFile = getCssForFxml(fxmlPath);
            if (cssFile != null) {
                URL css = Main.class.getResource(cssFile);
                if (css != null) {
                    scene.getStylesheets().add(css.toExternalForm());
                }
            }

            primaryStage.setScene(scene);
            primaryStage.setTitle(title);
            primaryStage.show();

        } catch (Exception e) {
            e.printStackTrace();
            ModernDialog.showError(primaryStage, "页面加载失败", e.getMessage());
        }
    }

    /**
     * 根据 FXML 路径获取对应的 CSS 文件路径
     */
    private static String getCssForFxml(String fxmlPath) {
        if (fxmlPath.contains("login")) {
            return "/ui/resources/login.css";
        } else if (fxmlPath.contains("register")) {
            return "/ui/resources/register.css";
        } else if (fxmlPath.contains("GameLobby")) {
            return "/ui/resources/GameLobby.css";
        } else if (fxmlPath.contains("Chessboard")) {
            return "/ui/resources/chessboard.css";
        }
        return null;
    }

    public static Stage getPrimaryStage() {
        return primaryStage;
    }

    public static ClientUser getCurrentUser() {
        return currentUser;
    }

    public static void setCurrentUser(ClientUser user) {
        currentUser = user;
    }

    public static TcpClient getTcpClient() {
        return tcpClient;
    }

    public static void setTcpClient(TcpClient client) {
        tcpClient = client;
    }

    public static void main(String[] args) {
        launch(args);
    }
}