package ui;

import client.ClientUser;
import client.HttpsClient;
import client.ServerConfig;
import client.TcpClient;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.net.URL;

/**
 * 主应用入口 - 管理全局状态和场景切换
 */
public class Main extends Application {

    private static final String GLOBAL_THEME_CSS = "/ui/resources/atlanta-nord-light.css";

    // ==================== 场景定义 ====================

    /**
     * 应用中所有场景的统一定义
     */
    public enum AppScene {
        WELCOME("中国象棋", "/ui/resources/welcome.fxml", "/ui/resources/welcome.css"),
        GAME_LOBBY("中国象棋 - 游戏大厅", "/ui/resources/GameLobby.fxml", "/ui/resources/GameLobby.css"),
        CHESSBOARD("中国象棋 - 对局中", "/ui/resources/Chessboard.fxml", "/ui/resources/chessboard.css"),
        
        // 已废弃 - 保留兼容性（重定向到 WELCOME）
        @Deprecated LOGIN("用户登录", "/ui/resources/welcome.fxml", "/ui/resources/welcome.css"),
        @Deprecated REGISTER("用户注册", "/ui/resources/welcome.fxml", "/ui/resources/welcome.css");

        public final String title;
        public final String fxmlPath;
        public final String cssPath;

        AppScene(String title, String fxmlPath, String cssPath) {
            this.title = title;
            this.fxmlPath = fxmlPath;
            this.cssPath = cssPath;
        }
    }

    // ==================== 全局状态 ====================

    private static Stage primaryStage;
    private static ClientUser currentUser;
    private static TcpClient tcpClient;
    private static HttpsClient httpsClient;

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        httpsClient = new HttpsClient(ServerConfig.getHost(), ServerConfig.getHttpsPort());
        primaryStage.setOnCloseRequest(event -> shutdownClients());
        // 直接启动欢迎界面
        switchTo(AppScene.WELCOME);
    }

    @Override
    public void stop() {
        shutdownClients();
    }

    // ==================== 统一场景切换 ====================

    /**
     * 切换到指定场景（使用默认标题）
     * @param scene 目标场景
     */
    public static void switchTo(AppScene scene) {
        switchTo(scene, scene.title);
    }

    /**
     * 切换到指定场景（使用自定义标题）
     * @param scene 目标场景
     * @param title 自定义标题
     */
    public static void switchTo(AppScene scene, String title) {
        try {
            // 加载 FXML
            FXMLLoader loader = new FXMLLoader(Main.class.getResource(scene.fxmlPath));
            Parent root = loader.load();

            Scene fxScene = new Scene(root, 1000, 650);

            // 1) 加载全局主题（Atlanta Nord Light）
            URL globalCss = Main.class.getResource(GLOBAL_THEME_CSS);
            if (globalCss != null) {
                fxScene.getStylesheets().add(globalCss.toExternalForm());
            }

            // 2) 加载页面补充样式（只做少量布局/类名补充）
            if (scene.cssPath != null) {
                URL pageCss = Main.class.getResource(scene.cssPath);
                if (pageCss != null) {
                    fxScene.getStylesheets().add(pageCss.toExternalForm());
                }
            }

            primaryStage.setScene(fxScene);
            primaryStage.setTitle(title);
            primaryStage.show();

        } catch (Exception e) {
            e.printStackTrace();
            ModernDialog.showError(primaryStage, "页面加载失败", e.getMessage());
        }
    }

    /**
     * @deprecated 请使用 {@link #switchTo(AppScene)} 或 {@link #switchTo(AppScene, String)}
     */
    @Deprecated
    public static void showWelcome() {
        switchTo(AppScene.WELCOME);
    }

    /**
     * @deprecated 请使用 {@link #switchTo(AppScene)} 或 {@link #switchTo(AppScene, String)}
     */
    @Deprecated
    public static void switchScene(String fxmlPath, String title) {
        // 兼容旧调用，映射到新接口
        AppScene scene = mapPathToScene(fxmlPath);
        if (scene != null) {
            switchTo(scene, title);
        } else {
            try {
                FXMLLoader loader = new FXMLLoader(Main.class.getResource(fxmlPath));
                Parent root = loader.load();
                Scene fxScene = new Scene(root);
                primaryStage.setScene(fxScene);
                primaryStage.setTitle(title);
                primaryStage.show();
            } catch (Exception e) {
                e.printStackTrace();
                ModernDialog.showError(primaryStage, "页面加载失败", e.getMessage());
            }
        }
    }

    private static AppScene mapPathToScene(String fxmlPath) {
        if (fxmlPath == null) return null;
        if (fxmlPath.contains("welcome")) return AppScene.WELCOME;
        if (fxmlPath.contains("login")) return AppScene.LOGIN;
        if (fxmlPath.contains("register")) return AppScene.REGISTER;
        if (fxmlPath.contains("GameLobby")) return AppScene.GAME_LOBBY;
        if (fxmlPath.contains("Chessboard")) return AppScene.CHESSBOARD;
        return null;
    }

    // ==================== Getter/Setter ====================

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

    public static HttpsClient getHttpsClient() {
        return httpsClient;
    }

    private static void shutdownClients() {
        if (tcpClient != null) {
            try {
                tcpClient.close();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                tcpClient = null;
            }
        }

        if (httpsClient != null) {
            try {
                httpsClient.close();
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                httpsClient = null;
            }
        }

        // 强制结束所有非守护线程（Controller 中的线程池等）
        Platform.exit();
        System.exit(0);
    }

    public static void main(String[] args) {
        launch(args);
    }
}