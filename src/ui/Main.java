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
import ui.components.ModernDialog;

import java.net.URL;

public class Main extends Application {

    private static final String GLOBAL_THEME_CSS = "/ui/resources/atlanta-nord-light.css";

    public enum AppScene {
        WELCOME("中国象棋", "/ui/resources/welcome.fxml", "/ui/resources/welcome.css"),
        GAME_LOBBY("中国象棋 - 游戏大厅", "/ui/resources/GameLobby.fxml", "/ui/resources/GameLobby.css"),
        CHESSBOARD("中国象棋 - 对局中", "/ui/resources/Chessboard.fxml", "/ui/resources/chessboard.css");

        public final String title;
        public final String fxmlPath;
        public final String cssPath;

        AppScene(String title, String fxmlPath, String cssPath) {
            this.title = title;
            this.fxmlPath = fxmlPath;
            this.cssPath = cssPath;
        }
    }

    private static Stage primaryStage;
    private static ClientUser currentUser;
    private static TcpClient tcpClient;
    private static HttpsClient httpsClient;

    @Override
    public void start(Stage stage) {
        primaryStage = stage;
        httpsClient = new HttpsClient(ServerConfig.getHost(), ServerConfig.getHttpsPort());
        primaryStage.setOnCloseRequest(event -> shutdownClients());
        switchTo(AppScene.WELCOME);
    }

    @Override
    public void stop() {
        shutdownClients();
    }

    public static void switchTo(AppScene scene) {
        switchTo(scene, scene.title);
    }

    public static void switchTo(AppScene scene, String title) {
        try {
            FXMLLoader loader = new FXMLLoader(Main.class.getResource(scene.fxmlPath));
            Parent root = loader.load();

            Scene fxScene = new Scene(root, 1000, 650);

            URL globalCss = Main.class.getResource(GLOBAL_THEME_CSS);
            if (globalCss != null) {
                fxScene.getStylesheets().add(globalCss.toExternalForm());
            }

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