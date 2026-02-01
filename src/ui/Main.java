package ui;

import client.ClientUser;
import client.HttpsClient;
import client.ServerConfig;
import client.TcpClient;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import ui.components.ModernDialog;

import java.net.URL;
import java.util.Random;

public class Main extends Application {

    private static final String GLOBAL_THEME_CSS = "/ui/resources/atlanta-nord-light.css";
    private static final String[] BACKGROUND_IMAGES = {
            "/ui/resources/img/BG1.jpg",
            "/ui/resources/img/BG2.jpg",
            "/ui/resources/img/BG3.jpg"
    };

    // 启动时随机选择背景图片
    private static Image backgroundImage;

    public enum AppScene {
        WELCOME("中国象棋", "/ui/resources/welcome.fxml", "/ui/resources/welcome.css"),
        GAME_LOBBY("中国象棋 - 游戏大厅", "/ui/resources/GameLobby2.fxml", "/ui/resources/GameLobby.css"),
        CHESSBOARD("中国象棋 - 对局中", "/ui/resources/Chessboard2.fxml", "/ui/resources/chessboard.css");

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
        // 随机选择背景图片
        loadRandomBackground();
        switchTo(AppScene.WELCOME);
    }

    private static void loadRandomBackground() {
        Random random = new Random();
        int index = random.nextInt(BACKGROUND_IMAGES.length);
        String bgPath = BACKGROUND_IMAGES[index];
        URL bgUrl = Main.class.getResource(bgPath);
        if (bgUrl != null) {
            backgroundImage = new Image(bgUrl.toExternalForm());
            System.out.println("加载背景图片: " + bgPath);
        }
    }

    private static ImageView createBackgroundImageView(double width, double height) {
        if (backgroundImage == null)
            return null;

        ImageView bgView = new ImageView(backgroundImage);
        bgView.setPreserveRatio(true);
        bgView.setSmooth(true);

        // 初始调整
        adjustBackgroundSize(bgView, width, height);

        return bgView;
    }

    private static void adjustBackgroundSize(ImageView bgView, double containerWidth, double containerHeight) {
        if (bgView == null || backgroundImage == null)
            return;

        double imgWidth = backgroundImage.getWidth();
        double imgHeight = backgroundImage.getHeight();

        if (imgWidth <= 0 || imgHeight <= 0)
            return;

        double scaleX = containerWidth / imgWidth;
        double scaleY = containerHeight / imgHeight;
        double scale = Math.max(scaleX, scaleY);

        bgView.setFitWidth(imgWidth * scale);
        bgView.setFitHeight(imgHeight * scale);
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

            StackPane rootWithBackground = new StackPane();
            rootWithBackground.setAlignment(Pos.CENTER);

            ImageView bgView = createBackgroundImageView(1000, 650);
            if (bgView != null) {
                rootWithBackground.getChildren().add(bgView);
            }

            root.setStyle("-fx-background-color: rgba(250, 250, 252, 0.5);");
            rootWithBackground.getChildren().add(root);

            Scene fxScene = new Scene(rootWithBackground, 1000, 650);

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

            if (bgView != null) {
                final ImageView finalBgView = bgView;
                ChangeListener<Number> sizeListener = (obs, oldVal, newVal) -> {
                    adjustBackgroundSize(finalBgView, fxScene.getWidth(), fxScene.getHeight());
                };
                fxScene.widthProperty().addListener(sizeListener);
                fxScene.heightProperty().addListener(sizeListener);
            }

            primaryStage.setScene(fxScene);
            primaryStage.setTitle(title);
            primaryStage.show();

        } catch (Exception e) {
            e.printStackTrace();
            ModernDialog.showError(primaryStage, "页面加载失败", e.getMessage());
        }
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
