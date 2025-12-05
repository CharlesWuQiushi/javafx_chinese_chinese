package ui;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.net.URL;

public class WelcomeUI extends Application {

    private Stage primaryStage;

    @Override
    public void start(Stage primaryStage) {
        this.primaryStage = primaryStage;

        Button btnRegister = new Button("注册");
        Button btnLogin = new Button("登录");

        btnRegister.getStyleClass().add("welcome-button");
        btnLogin.getStyleClass().add("welcome-button");

        btnRegister.setOnAction(e -> openNewWindow("/ui/resources/register.fxml", "用户注册"));
        btnLogin.setOnAction(e -> openNewWindow("/ui/resources/login.fxml", "用户登录"));

        HBox buttonBox = new HBox(200);
        buttonBox.setAlignment(Pos.CENTER);
        buttonBox.getChildren().addAll(btnLogin, btnRegister);

        Region spacer = new Region();
        spacer.setPrefHeight(350);

        VBox root = new VBox(spacer, buttonBox);
        root.getStyleClass().add("welcome-pane");

        URL css = getClass().getResource("/ui/resources/welcome.css");
        if (css != null) {
            root.getStylesheets().add(css.toExternalForm());
        }

        Scene scene = new Scene(root, 800, 600);
        primaryStage.setTitle("欢迎界面");
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    /**
     * 打开新窗口，并关闭欢迎界面
     */
    private void openNewWindow(String fxmlPath, String title) {
        try {
            // 1. 加载 FXML
            FXMLLoader loader = new FXMLLoader(getClass().getResource(fxmlPath));
            VBox root = loader.load();

            // 2. 创建 Scene（必须先创建 Scene！）
            Scene scene = new Scene(root, 500, 550);

            // 3. 加载对应的 CSS
            String cssFile = fxmlPath.contains("login") ? "login.css" : "register.css";
            URL css = getClass().getResource("/ui/resources/" + cssFile);
            if (css != null) {
                scene.getStylesheets().add(css.toExternalForm());
            } else {
                System.err.println("⚠️ CSS 文件未找到: " + cssFile);
            }

            // 4. 显示新窗口
            Stage stage = new Stage();
            stage.setScene(scene);
            stage.setTitle(title);
            stage.show();

            // 5. 关闭欢迎界面
            primaryStage.close();

        } catch (Exception ex) {
            ex.printStackTrace();
            // 弹窗提示更友好
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("错误");
            alert.setHeaderText("无法打开窗口");
            alert.setContentText("路径: " + fxmlPath + "\n错误: " + ex.getMessage());
            alert.showAndWait();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}