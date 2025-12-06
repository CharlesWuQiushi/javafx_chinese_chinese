package client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.net.ssl.*;
import java.io.*;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TCP 客户端
 * 用于与服务器进行实时对局通信
 * 
 * 架构设计：
 * - 本类向 UI 层开放请求接口（createSession, joinSession, move 等）
 * - UI 层实现 TcpEventListener 接口响应服务器推送事件
 * 
 * 使用 Java 25 现代特性：
 * - sealed interface + record 定义类型安全的事件数据
 * - 虚拟线程（Virtual Threads）处理异步 I/O
 * - 模式匹配简化事件处理
 */
public class TcpClient implements AutoCloseable {

    private static final ObjectMapper mapper = new ObjectMapper();
    
    private final String host;
    private final int port;
    private final TcpEventListener listener;
    
    private SSLSocket socket;
    private BufferedReader reader;
    private BufferedWriter writer;
    
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean authenticated = new AtomicBoolean(false);
    private String token;
    
    // 使用虚拟线程执行器
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private Future<?> readerTask;

    // ==================== 数据类型定义（Sealed Interface + Record） ====================

    /** 重连状态 */
    public record ReconnectState(
        boolean hasOngoingSession,
        int pendingSessionCount,
        OngoingSession ongoingSession,
        List<PendingSessionInfo> pendingSessions
    ) {}

    /** 进行中的对局 */
    public record OngoingSession(
        String sessionId,
        String fenCode,
        String currentSide,
        String currentPlayerId,
        String redPlayerId,
        String blackPlayerId,
        boolean isTimed,
        int moveCount,
        List<MoveRecord> movesHistory
    ) {}

    /** 待处理的对局邀请 */
    public record PendingSessionInfo(
        String sessionId,
        String creatorUsername,
        String targetUsername,
        boolean isCreator,
        String yourSide,
        boolean isTimed,
        int duration,
        String fenCode,
        boolean creatorReady,
        boolean targetReady,
        boolean targetJoined
    ) {}

    /** 走棋记录 */
    public record MoveRecord(
        int fromX, int fromY,
        int toX, int toY,
        String notationChn,
        String notationEng
    ) {}

    /** 收到的对局邀请 */
    public record SessionInvite(
        String sessionId,
        String fromUsername,
        String yourSide,
        boolean isTimed,
        int duration,
        String fenCode
    ) {}

    /** 创建对局成功 */
    public record SessionCreated(
        String sessionId,
        String targetUsername,
        String fenCode,
        boolean isRed,
        boolean isTimed,
        int duration,
        String message
    ) {}

    /** 对局开始信息 */
    public record GameStartInfo(
        String sessionId,
        String redPlayerId,
        String blackPlayerId,
        boolean isTimed,
        int duration,
        String fenCode,
        String currentSide,
        String message
    ) {}

    /** 走棋信息 */
    public record MoveInfo(
        String sessionId,
        String playerId,
        int fromX, int fromY,
        int toX, int toY,
        String notationChn,
        String notationEng,
        String fenCode,
        String currentSide,
        String verdict,
        boolean isCheck,
        String message
    ) {}

    /** 悔棋信息 */
    public record UndoInfo(
        String sessionId,
        String playerId,
        String fenCode,
        String currentSide
    ) {}

    /** 认输信息 */
    public record ResignInfo(
        String sessionId,
        String playerId,
        String winnerId,
        String result,
        String message
    ) {}

    /** 对局结束信息 */
    public record GameEndInfo(
        String sessionId,
        String winnerId,
        String result,
        String verdict,
        String message
    ) {}

    /** 游戏状态信息 */
    public record GameStateInfo(
        String sessionId,
        String fenCode,
        String currentSide,
        String currentPlayerId,
        String redPlayerId,
        String blackPlayerId,
        boolean isTimed,
        int moveCount
    ) {}

    // ==================== 构造器 ====================

    /**
     * 创建 TCP 客户端
     * @param host 服务器地址
     * @param port 服务器端口
     * @param listener 事件监听器（UI 层实现）
     */
    public TcpClient(String host, int port, TcpEventListener listener) {
        this.host = host;
        this.port = port;
        this.listener = listener;
    }

    /**
     * 使用默认配置创建客户端 (localhost:9000)
     */
    public TcpClient(TcpEventListener listener) {
        this("localhost", 9000, listener);
    }

    // ==================== 连接管理 ====================

    /**
     * 连接到服务器
     * @param token 用户认证 token（从 HttpsClient 登录获取）
     */
    public void connect(String token) {
        if (connected.get()) {
            listener.onError("ALREADY_CONNECTED", "Already connected to server");
            return;
        }
        
        this.token = token;
        
        executor.submit(() -> {
            try {
                // 创建 SSL 连接
                socket = createTrustAllSocket(host, port);
                reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream()));
                
                connected.set(true);
                
                // 启动读取线程
                readerTask = executor.submit(this::readLoop);
                
                // 发送认证 ping（触发服务器发送 RECONNECT_STATE）
                sendCommand("PING");
                
            } catch (Exception e) {
                listener.onError("CONNECTION_FAILED", "Failed to connect: " + e.getMessage());
            }
        });
    }

    /**
     * 断开连接
     */
    public void disconnect() {
        if (!connected.get()) return;
        
        connected.set(false);
        authenticated.set(false);
        
        try {
            if (readerTask != null) readerTask.cancel(true);
            if (socket != null) socket.close();
        } catch (Exception ignored) {}
        
        listener.onDisconnected("Client disconnected");
    }

    /**
     * 检查是否已连接
     */
    public boolean isConnected() {
        return connected.get();
    }

    /**
     * 检查是否已认证
     */
    public boolean isAuthenticated() {
        return authenticated.get();
    }

    @Override
    public void close() {
        disconnect();
        executor.shutdown();
    }

    // ==================== Phase 1: 对局设置 API ====================

    /**
     * 创建对局邀请
     * @param targetUsername 目标用户名
     * @param isRed 本方是否执红（先手）
     * @param fenCode 初始棋盘布局（null 使用标准开局）
     * @param isTimed 是否计时
     * @param duration 每方时间（秒）
     */
    public void createSession(String targetUsername, boolean isRed, String fenCode, boolean isTimed, int duration) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "CREATE_SESSION");
        cmd.put("target_username", targetUsername);
        cmd.put("is_red", isRed);
        if (fenCode != null) cmd.put("fen_code", fenCode);
        cmd.put("is_timed", isTimed);
        cmd.put("duration", duration);
        sendCommandAsync(cmd);
    }

    /**
     * 创建对局邀请（使用默认设置：本方红方，标准开局，10分钟）
     */
    public void createSession(String targetUsername) {
        createSession(targetUsername, true, null, true, 600);
    }

    /**
     * 加入对局
     * @param sessionId 对局 ID
     */
    public void joinSession(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "JOIN_SESSION");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    /**
     * 准备就绪
     * @param sessionId 对局 ID
     */
    public void ready(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "READY");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    /**
     * 取消对局
     * @param sessionId 对局 ID
     */
    public void cancelSession(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "CANCEL_SESSION");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    // ==================== Phase 2: 游戏操作 API ====================

    /**
     * 走棋
     * @param sessionId 对局 ID
     * @param fromX 起始 X
     * @param fromY 起始 Y
     * @param toX 目标 X
     * @param toY 目标 Y
     */
    public void move(String sessionId, int fromX, int fromY, int toX, int toY) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "MOVE");
        cmd.put("session_id", sessionId);
        cmd.put("from_x", fromX);
        cmd.put("from_y", fromY);
        cmd.put("to_x", toX);
        cmd.put("to_y", toY);
        sendCommandAsync(cmd);
    }

    /**
     * 悔棋（仅非计时对局可用）
     * @param sessionId 对局 ID
     */
    public void undo(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "UNDO");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    /**
     * 请求和棋
     * @param sessionId 对局 ID
     */
    public void drawRequest(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "DRAW_REQUEST");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    /**
     * 回复和棋请求
     * @param sessionId 对局 ID
     * @param accepted 是否接受
     */
    public void drawReply(String sessionId, boolean accepted) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "DRAW_REPLY");
        cmd.put("session_id", sessionId);
        cmd.put("accepted", accepted);
        sendCommandAsync(cmd);
    }

    /**
     * 认输
     * @param sessionId 对局 ID
     */
    public void resign(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "RESIGN");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    // ==================== 工具 API ====================

    /**
     * 获取当前游戏状态
     * @param sessionId 对局 ID
     */
    public void getState(String sessionId) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", "GET_STATE");
        cmd.put("session_id", sessionId);
        sendCommandAsync(cmd);
    }

    /**
     * 发送心跳
     */
    public void ping() {
        sendCommand("PING");
    }

    // ==================== 内部方法 ====================

    private void sendCommand(String command) {
        var cmd = mapper.createObjectNode();
        cmd.put("command", command);
        sendCommandAsync(cmd);
    }

    private void sendCommandAsync(ObjectNode cmd) {
        if (!connected.get()) {
            listener.onError("NOT_CONNECTED", "Not connected to server");
            return;
        }
        
        cmd.put("token", token);
        
        executor.submit(() -> {
            try {
                String json = mapper.writeValueAsString(cmd);
                synchronized (writer) {
                    writer.write(json);
                    writer.newLine();
                    writer.flush();
                }
            } catch (Exception e) {
                listener.onError("SEND_FAILED", "Failed to send command: " + e.getMessage());
            }
        });
    }

    private void readLoop() {
        try {
            String line;
            while (connected.get() && (line = reader.readLine()) != null) {
                try {
                    var json = mapper.readTree(line);
                    handleServerMessage(json);
                } catch (Exception e) {
                    listener.onError("PARSE_ERROR", "Failed to parse server message: " + e.getMessage());
                }
            }
        } catch (Exception e) {
            if (connected.get()) {
                connected.set(false);
                authenticated.set(false);
                listener.onDisconnected("Connection lost: " + e.getMessage());
            }
        }
    }

    private void handleServerMessage(JsonNode json) {
        String type = json.path("type").asText();
        
        switch (type) {
            // 连接状态
            case "CONNECTED" -> {
                listener.onConnected(json.path("message").asText());
            }
            case "KICKED" -> {
                disconnect();
                listener.onKicked(json.path("reason").asText());
            }
            case "ERROR" -> {
                listener.onError(
                    json.path("code").asText(),
                    json.path("message").asText()
                );
            }
            
            // 心跳
            case "PONG" -> listener.onPong();
            case "PING", "HEARTBEAT" -> listener.onHeartbeat();
            
            // 重连状态
            case "RECONNECT_STATE" -> {
                authenticated.set(true);
                listener.onAuthenticated(parseReconnectState(json));
            }
            
            // 对局邀请
            case "SESSION_INVITE" -> {
                listener.onSessionInvite(new SessionInvite(
                    json.path("session_id").asText(),
                    json.path("from_username").asText(),
                    json.path("your_side").asText(),
                    json.path("is_timed").asBoolean(),
                    json.path("duration").asInt(),
                    json.path("fen_code").asText()
                ));
            }
            case "SESSION_CREATED" -> {
                listener.onSessionCreated(new SessionCreated(
                    json.path("session_id").asText(),
                    json.path("target_username").asText(),
                    json.path("fen_code").asText(),
                    json.path("is_red").asBoolean(),
                    json.path("is_timed").asBoolean(),
                    json.path("duration").asInt(),
                    json.path("message").asText()
                ));
            }
            case "SESSION_CANCELLED" -> {
                listener.onSessionCancelled(
                    json.path("session_id").asText(),
                    json.path("message").asText()
                );
            }
            case "SESSION_AUTO_CANCELLED" -> {
                listener.onSessionAutoCancelled(
                    json.path("session_id").asText(),
                    json.path("reason").asText()
                );
            }
            
            // 对局准备
            case "PLAYER_JOINED" -> {
                listener.onPlayerJoined(
                    json.path("session_id").asText(),
                    json.path("username").asText()
                );
            }
            case "PLAYER_READY" -> {
                listener.onPlayerReady(
                    json.path("session_id").asText(),
                    json.path("username").asText()
                );
            }
            case "GAME_START" -> {
                listener.onGameStart(new GameStartInfo(
                    json.path("session_id").asText(),
                    json.path("red_player_id").asText(),
                    json.path("black_player_id").asText(),
                    json.path("is_timed").asBoolean(),
                    json.path("duration").asInt(),
                    json.path("fen_code").asText(),
                    json.path("current_side").asText(),
                    json.path("message").asText()
                ));
            }
            
            // 游戏进行
            case "MOVE" -> {
                listener.onMove(new MoveInfo(
                    json.path("session_id").asText(),
                    json.path("player_id").asText(),
                    json.path("from_x").asInt(),
                    json.path("from_y").asInt(),
                    json.path("to_x").asInt(),
                    json.path("to_y").asInt(),
                    json.path("notation_chn").asText(),
                    json.path("notation_eng").asText(),
                    json.path("fen_code").asText(),
                    json.path("current_side").asText(),
                    json.path("verdict").asText(),
                    json.path("is_check").asBoolean(),
                    json.path("message").asText(null)
                ));
            }
            case "UNDO" -> {
                listener.onUndo(new UndoInfo(
                    json.path("session_id").asText(),
                    json.path("player_id").asText(),
                    json.path("fen_code").asText(),
                    json.path("current_side").asText()
                ));
            }
            case "DRAW_REQUEST" -> {
                listener.onDrawRequest(
                    json.path("session_id").asText(),
                    json.path("player_id").asText()
                );
            }
            case "DRAW_REPLY" -> {
                listener.onDrawReply(
                    json.path("session_id").asText(),
                    json.path("player_id").asText(),
                    json.path("accepted").asBoolean(),
                    json.path("result").asText(null)
                );
            }
            case "RESIGN" -> {
                listener.onResign(new ResignInfo(
                    json.path("session_id").asText(),
                    json.path("player_id").asText(),
                    json.path("winner_id").asText(),
                    json.path("result").asText(),
                    json.path("message").asText()
                ));
            }
            case "GAME_END" -> {
                listener.onGameEnd(new GameEndInfo(
                    json.path("session_id").asText(),
                    json.path("winner_id").asText(),
                    json.path("result").asText(),
                    json.path("verdict").asText(),
                    json.path("message").asText()
                ));
            }
            
            // 游戏状态
            case "GAME_STATE" -> {
                listener.onGameState(new GameStateInfo(
                    json.path("session_id").asText(),
                    json.path("fen_code").asText(),
                    json.path("current_side").asText(),
                    json.path("current_player_id").asText(),
                    json.path("red_player_id").asText(),
                    json.path("black_player_id").asText(),
                    json.path("is_timed").asBoolean(),
                    json.path("move_count").asInt()
                ));
            }
            
            default -> {
                // 未知消息类型，记录但不报错
                System.err.println("Unknown server message type: " + type);
            }
        }
    }

    private ReconnectState parseReconnectState(JsonNode json) {
        OngoingSession ongoingSession = null;
        if (json.has("ongoing_session") && !json.get("ongoing_session").isNull()) {
            var s = json.get("ongoing_session");
            var movesHistory = parseMoveRecords(s.path("moves_history"));
            ongoingSession = new OngoingSession(
                s.path("session_id").asText(),
                s.path("fen_code").asText(),
                s.path("current_side").asText(),
                s.path("current_player_id").asText(),
                s.path("red_player_id").asText(),
                s.path("black_player_id").asText(),
                s.path("is_timed").asBoolean(),
                s.path("move_count").asInt(),
                movesHistory
            );
        }
        
        var pendingSessions = new java.util.ArrayList<PendingSessionInfo>();
        if (json.has("pending_sessions")) {
            for (var p : json.get("pending_sessions")) {
                pendingSessions.add(new PendingSessionInfo(
                    p.path("session_id").asText(),
                    p.path("creator_username").asText(),
                    p.path("target_username").asText(),
                    p.path("is_creator").asBoolean(),
                    p.path("your_side").asText(),
                    p.path("is_timed").asBoolean(),
                    p.path("duration").asInt(),
                    p.path("fen_code").asText(),
                    p.path("creator_ready").asBoolean(),
                    p.path("target_ready").asBoolean(),
                    p.path("target_joined").asBoolean()
                ));
            }
        }
        
        return new ReconnectState(
            json.path("has_ongoing_session").asBoolean(),
            json.path("pending_session_count").asInt(),
            ongoingSession,
            List.copyOf(pendingSessions)
        );
    }

    private List<MoveRecord> parseMoveRecords(JsonNode node) {
        var list = new java.util.ArrayList<MoveRecord>();
        if (node != null && node.isArray()) {
            for (var m : node) {
                list.add(new MoveRecord(
                    m.path("from_x").asInt(),
                    m.path("from_y").asInt(),
                    m.path("to_x").asInt(),
                    m.path("to_y").asInt(),
                    m.path("notation_chn").asText(),
                    m.path("notation_eng").asText()
                ));
            }
        }
        return List.copyOf(list);
    }

    /**
     * 创建信任所有证书的 SSL Socket（用于自签名证书）
     */
    private static SSLSocket createTrustAllSocket(String host, int port) throws Exception {
        TrustManager[] trustAllCerts = {
            new X509TrustManager() {
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                public void checkServerTrusted(X509Certificate[] certs, String authType) {}
            }
        };

        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(null, trustAllCerts, new SecureRandom());
        
        SSLSocketFactory factory = sslContext.getSocketFactory();
        SSLSocket socket = (SSLSocket) factory.createSocket(host, port);
        socket.startHandshake();
        
        return socket;
    }

    // ==================== 测试入口 ====================

    public static void main(String[] args) {
        // 创建一个简单的事件监听器用于测试
        var listener = new TcpEventListener() {
            @Override public void onConnected(String message) {
                System.out.println("[CONNECTED] " + message);
            }
            @Override public void onDisconnected(String reason) {
                System.out.println("[DISCONNECTED] " + reason);
            }
            @Override public void onAuthenticated(ReconnectState state) {
                System.out.println("[AUTHENTICATED] ongoing=" + state.hasOngoingSession() 
                    + ", pending=" + state.pendingSessionCount());
            }
            @Override public void onKicked(String reason) {
                System.out.println("[KICKED] " + reason);
            }
            @Override public void onError(String code, String message) {
                System.err.println("[ERROR] " + code + ": " + message);
            }
            @Override public void onSessionInvite(SessionInvite invite) {
                System.out.println("[INVITE] from " + invite.fromUsername() + ", side=" + invite.yourSide());
            }
            @Override public void onSessionCreated(SessionCreated session) {
                System.out.println("[CREATED] session=" + session.sessionId());
            }
            @Override public void onSessionCancelled(String sessionId, String message) {
                System.out.println("[CANCELLED] " + sessionId + ": " + message);
            }
            @Override public void onSessionAutoCancelled(String sessionId, String reason) {
                System.out.println("[AUTO_CANCELLED] " + sessionId + ": " + reason);
            }
            @Override public void onPlayerJoined(String sessionId, String username) {
                System.out.println("[JOINED] " + username + " joined " + sessionId);
            }
            @Override public void onPlayerReady(String sessionId, String username) {
                System.out.println("[READY] " + username + " ready in " + sessionId);
            }
            @Override public void onGameStart(GameStartInfo info) {
                System.out.println("[GAME_START] " + info.sessionId() + ", " + info.message());
            }
            @Override public void onMove(MoveInfo move) {
                System.out.println("[MOVE] " + move.notationChn() + " verdict=" + move.verdict());
            }
            @Override public void onUndo(UndoInfo undo) {
                System.out.println("[UNDO] by " + undo.playerId());
            }
            @Override public void onDrawRequest(String sessionId, String playerId) {
                System.out.println("[DRAW_REQUEST] from " + playerId);
            }
            @Override public void onDrawReply(String sessionId, String playerId, boolean accepted, String result) {
                System.out.println("[DRAW_REPLY] accepted=" + accepted);
            }
            @Override public void onResign(ResignInfo resign) {
                System.out.println("[RESIGN] " + resign.playerId() + " resigned, winner=" + resign.winnerId());
            }
            @Override public void onGameEnd(GameEndInfo end) {
                System.out.println("[GAME_END] " + end.result() + ": " + end.message());
            }
            @Override public void onGameState(GameStateInfo state) {
                System.out.println("[STATE] side=" + state.currentSide() + ", moves=" + state.moveCount());
            }
        };
        
        // 测试流程
        System.out.println("=== TCP Client Test ===");
        System.out.println("First, login via HTTPS to get token...");
        
        var httpsClient = new HttpsClient();
        var loginResult = httpsClient.login("testuser", "Test123!");
        
        if (loginResult instanceof HttpsClient.LoginResult.Success success) {
            System.out.println("Login successful! Token: " + success.token().substring(0, 20) + "...");
            
            try (var tcpClient = new TcpClient(listener)) {
                System.out.println("\nConnecting to TCP server...");
                tcpClient.connect(success.token());
                
                // 等待连接建立
                Thread.sleep(2000);
                
                if (tcpClient.isConnected()) {
                    System.out.println("Connected! Sending ping...");
                    tcpClient.ping();
                    
                    // 等待响应
                    Thread.sleep(1000);
                }
                
                System.out.println("\nTest complete. Disconnecting...");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                System.err.println("Test interrupted");
            }
        } else {
            System.err.println("Login failed: " + loginResult.error());
        }
    }
}
