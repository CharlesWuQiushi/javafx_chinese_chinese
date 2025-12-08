package ui;

import javafx.application.Application;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import java.net.URL;

/**
 * 欢迎界面
 * 纯 Java 代码构建（不使用 FXML）
 */
public class WelcomeUI extends Application {

    private Stage primaryStage;

    @Override
    public void start(Stage primaryStage) {
        this.primaryStage = primaryStage;

        Button btnRegister = new Button("注册");
        Button btnLogin = new Button("登录");

        btnRegister.getStyleClass().add("welcome-button");
        btnLogin.getStyleClass().add("welcome-button");

        // 使用 Main.switchScene 统一导航
        btnRegister.setOnAction(e -> Main.switchScene("/ui/resources/register.fxml", "用户注册"));
        btnLogin.setOnAction(e -> Main.switchScene("/ui/resources/login.fxml", "用户登录"));

        HBox buttonBox = new HBox(200);
        buttonBox.setAlignment(Pos.CENTER);
        buttonBox.getChildren().addAll(btnLogin, btnRegister);

        // ========== 测试按钮（临时） ==========
        Button btnTestLobby = new Button("测试大厅");
        Button btnTestBoard = new Button("测试棋盘");
        
        btnTestLobby.setStyle("-fx-font-size: 14px; -fx-padding: 10 20;");
        btnTestBoard.setStyle("-fx-font-size: 14px; -fx-padding: 10 20;");
        
        btnTestLobby.setOnAction(e -> Main.switchScene("/ui/resources/GameLobby.fxml", "游戏大厅"));
        btnTestBoard.setOnAction(e -> Main.switchScene("/ui/resources/Chessboard.fxml", "棋盘测试"));
        
        HBox testBox = new HBox(20, btnTestLobby, btnTestBoard);
        testBox.setAlignment(Pos.CENTER);
        // ========== 测试按钮结束 ==========

        Region spacer = new Region();
        spacer.setPrefHeight(300);
        
        Region spacer2 = new Region();
        spacer2.setPrefHeight(50);

        VBox root = new VBox(spacer, buttonBox, spacer2, testBox);
        root.getStyleClass().add("welcome-pane");

        URL css = getClass().getResource("/ui/resources/welcome.css");
        if (css != null) {
            root.getStylesheets().add(css.toExternalForm());
        }

        Scene scene = new Scene(root, 800, 600);
        primaryStage.setTitle("中国象棋 - 欢迎");
        primaryStage.setScene(scene);
        primaryStage.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}