package client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.net.ssl.*;

import org.bouncycastle.cert.ocsp.Req;

import java.io.*;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static server.JsonHelpers.*;

/**
 * TCP 客户端 - 与中国象棋服务器进行实时通信
 * <p>
 * 架构设计：
 * - 本类向 UI 层开放请求接口（createPending, move 等）
 * - UI 层实现 {@link EventHandler} 接口响应服务器推送事件
 * <p>
 * 使用 Java 25 现代特性：
 * - sealed interface + record 定义类型安全的事件数据
 * - 虚拟线程（Virtual Threads）处理异步 I/O
 * - 模式匹配简化事件处理
 */
public class TcpClient implements AutoCloseable {

    // ==================== 配置常量 ====================
    
    private static final long HEARTBEAT_INTERVAL_MS = 15_000;
    private static final long READ_TIMEOUT_MS = 45_000;

    // ==================== 数据类型：服务器事件 ====================

    /**
     * 服务器推送的所有事件类型（sealed hierarchy）
     */
    public sealed interface ServerEvent {
        /** 连接/认证事件 */
        sealed interface ConnectionEvent extends ServerEvent {}
        /** 对局准备阶段事件（Phase 1） */
        sealed interface PendingEvent extends ServerEvent {}
        /** 游戏进行阶段事件（Phase 2） */
        sealed interface GameEvent extends ServerEvent {}
    }

    // --- 连接事件 ---
    public record Connected(String message) implements ServerEvent.ConnectionEvent {}
    public record Authenticated(ReconnectState state) implements ServerEvent.ConnectionEvent {}
    public record Kicked(String reason) implements ServerEvent.ConnectionEvent {}
    public record Disconnected(String reason) implements ServerEvent.ConnectionEvent {}
    public record RequestError(String code, String message) implements ServerEvent.ConnectionEvent {}
    public record Pong() implements ServerEvent.ConnectionEvent {}

    // --- Phase 1: 对局准备事件 ---
    public record SessionCreated(PendingSessionInfo session) implements ServerEvent.PendingEvent {}
    public record SessionInvite(PendingSessionInfo session, String message) implements ServerEvent.PendingEvent {}
    public record InviteSent(String targetUsername) implements ServerEvent.PendingEvent {}
    public record InvitationDeclined(String sessionId, String declinedBy) implements ServerEvent.PendingEvent {}
    public record InvitationAutoDeclined(String sessionId, String reason) implements ServerEvent.PendingEvent {}
    public record PlayerJoined(String sessionId, String userId, String username) implements ServerEvent.PendingEvent {}
    public record PlayerQuit(String sessionId, String userId, String username) implements ServerEvent.PendingEvent {}
    public record PlayerReady(String sessionId, String userId, String username, boolean ready) implements ServerEvent.PendingEvent {}
    public record SessionCancelled(String sessionId, String cancelledBy, String message) implements ServerEvent.PendingEvent {}

    // --- Phase 2: 游戏进行事件 ---
    public record GameStart(GameSessionInfo session, String message) implements ServerEvent.GameEvent {}
    public record Move(String sessionId, String playerId, MoveInfo move, 
                       String fenCode, String currentSide, int moveCount,
                       boolean isCheck, String verdict) implements ServerEvent.GameEvent {}
    public record Undo(String sessionId, String playerId, String fenCode, 
                       String currentSide, int moveCount, int undoSteps) implements ServerEvent.GameEvent {}
    public record DrawRequest(String sessionId, String playerId) implements ServerEvent.GameEvent {}
    public record DrawReply(String sessionId, String playerId, boolean accepted, 
                            String result, String message) implements ServerEvent.GameEvent {}
    public record Resign(String sessionId, String playerId, String winnerId, 
                         String result, String message) implements ServerEvent.GameEvent {}
    public record GameEnd(String sessionId, String winnerId, String result, 
                          String verdict, String message) implements ServerEvent.GameEvent {}
    public record GameState(GameSessionInfo session) implements ServerEvent.GameEvent {}

    // ==================== 数据类型：复合结构 ====================

    /** 重连状态 */
    public record ReconnectState(
        GameSessionInfo ongoingSession,           // 进行中的对局（可能为 null）
        PendingSessionInfo pendingSession,        // 待开始的对局（可能为 null）
        List<PendingSessionInfo> invitations      // 收到的邀请列表
    ) {
        public boolean hasOngoingSession() { return ongoingSession != null; }
        public boolean hasPendingSession() { return pendingSession != null; }
    }

    /** 待开始的对局信息 */
    public record PendingSessionInfo(
        String sessionId,
        String creatorId,
        String creatorUsername,
        String creatorSide,           // "RED" or "BLACK"
        String targetId,              // null if not joined
        String targetUsername,        // null if not joined
        String fenCode,
        boolean isTimed,
        int durationPerSide,
        int durationPerMove,
        boolean creatorReady,
        boolean targetReady
    ) {
        public boolean isTargetJoined() { return targetId != null; }
    }

    /** 进行中的对局信息 */
    public record GameSessionInfo(
        String sessionId,
        String redPlayerId,
        String redPlayerName,
        String blackPlayerId,
        String blackPlayerName,
        boolean isTimed,
        int durationPerSide,
        int durationPerMove,
        boolean isRedFirst,           // 是否红方先手
        String currentSide,           // "RED" or "BLACK"  
        String currentPlayerId,
        String fenCode,
        int moveCount,
        List<String> boardHistory,    // FEN codes
        List<MoveInfo> movesHistory
    ) {}

    /** 走棋信息 */
    public record MoveInfo(
        int fromX, int fromY,
        int toX, int toY,
        String notationChn,
        String notationEng
    ) {}

    // ==================== 事件处理器接口 ====================

    /**
     * UI 层实现此接口以响应服务器事件
     */
    @FunctionalInterface
    public interface EventHandler {
        void onEvent(ServerEvent event);
    }

    // ==================== 客户端状态 ====================

    private final String host;
    private final int port;
    private final EventHandler handler;
    
    private java.net.Socket socket;
    private BufferedReader reader;
    private BufferedWriter writer;
    
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean authenticated = new AtomicBoolean(false);
    private String token;
    
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private Future<?> readerTask;
    private ScheduledExecutorService heartbeatScheduler;
    private final AtomicLong lastMessageTime = new AtomicLong(0);

    // ==================== 构造器 ====================

    public TcpClient(String host, int port, EventHandler handler) {
        this.host = host;
        this.port = port;
        this.handler = handler;
    }

    public TcpClient(EventHandler handler) {
        this(ServerConfig.getHost(), ServerConfig.getTcpPort(), handler);
    }

    // ==================== 连接管理 ====================

    public void connect(String token) {
        if (connected.get()) {
            emit(new RequestError("ALREADY_CONNECTED", "Already connected to server"));
            return;
        }
        this.token = token;
        
        executor.submit(() -> {
            try {
                socket = createTrustAllSocket(host, port);
                reader = new BufferedReader(new InputStreamReader(socket.getInputStream()));
                writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream()));
                connected.set(true);
                lastMessageTime.set(System.currentTimeMillis());
                
                readerTask = executor.submit(this::readLoop);
                startHeartbeat();

                send(mapper.createObjectNode().put("command", "PING"));
            } catch (Exception e) {
                emit(new RequestError("CONNECTION_FAILED", "Failed to connect: " + e.getMessage()));
            }
        });
    }

    public void disconnect() {
        if (!connected.compareAndSet(true, false)) return;
        authenticated.set(false);
        stopHeartbeat();
        try {
            if (readerTask != null) readerTask.cancel(true);
            if (socket != null) socket.close();
        } catch (Exception ignored) {}
        emit(new Disconnected("Client disconnected"));
    }

    public boolean isConnected() { return connected.get(); }
    public boolean isAuthenticated() { return authenticated.get(); }

    @Override
    public void close() {
        disconnect();
        executor.shutdown();
    }

    // ==================== Phase 1: 对局设置请求 ====================

    /** 创建待处理对局 */
    public void createPending(boolean isRed, String fenCode, boolean isTimed, int durationPerSide, int durationPerMove, boolean isRedFirst) {
        var cmd = mapper.createObjectNode()
			.put("command", "CREATE_PENDING")
			.put("is_red", isRed)
			.put("is_timed", isTimed)
			.put("duration", durationPerSide)
			.put("duration_per_move", durationPerMove)
			.put("is_red_first", isRedFirst);
        if (fenCode != null) cmd.put("fen_code", fenCode);
        send(cmd);
    }

    /** 创建待处理对局（默认设置：红方先手） */
    public void createPending() {
        createPending(true, null, true, 600, 120, true);
    }

    /** 邀请用户加入对局 */
    public void invite(String sessionId, String targetUsername) {
        send(mapper.createObjectNode()
            .put("command", "INVITE")
            .put("session_id", sessionId)
            .put("target_username", targetUsername));
    }

    /** 接受邀请加入对局 */
    public void joinPending(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "JOIN_PENDING")
            .put("session_id", sessionId));
    }

    /** 拒绝邀请 */
    public void declineInvitation(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "DECLINE_INVITATION")
            .put("session_id", sessionId));
    }

    /** 退出已加入的待处理对局（target 调用） */
    public void quitPending(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "QUIT_PENDING")
            .put("session_id", sessionId));
    }

    /** 取消整个对局（创建者调用） */
    public void abandonPending(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "ABANDON_PENDING")
            .put("session_id", sessionId));
    }

    /** 设置准备状态 */
    public void setReady(String sessionId, boolean ready) {
        send(mapper.createObjectNode()
            .put("command", ready ? "READY_SET" : "READY_UNSET")
            .put("session_id", sessionId));
    }

    // ==================== Phase 2: 游戏操作请求 ====================

    /** 走棋 */
    public void move(String sessionId, int fromX, int fromY, int toX, int toY) {
        send(mapper.createObjectNode()
            .put("command", "MOVE")
            .put("session_id", sessionId)
            .put("from_x", fromX).put("from_y", fromY)
            .put("to_x", toX).put("to_y", toY));
    }

    /** 悔棋 */
    public void undo(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "UNDO")
            .put("session_id", sessionId));
    }

    /** 请求和棋 */
    public void requestDraw(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "DRAW_REQUEST")
            .put("session_id", sessionId));
    }

    /** 回复和棋请求 */
    public void replyDraw(String sessionId, boolean accept) {
        send(mapper.createObjectNode()
            .put("command", "DRAW_REPLY")
            .put("session_id", sessionId)
            .put("accepted", accept));
    }

    /** 认输 */
    public void resign(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "RESIGN")
            .put("session_id", sessionId));
    }

    /** 获取当前状态 */
    public void getState(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "GET_STATE")
            .put("session_id", sessionId));
    }

    /** 心跳 */
    public void ping() {
        send(mapper.createObjectNode().put("command", "PING"));
    }

    // ==================== 内部实现 ====================

    private void emit(ServerEvent event) {
        try {
            handler.onEvent(event);
        } catch (Exception e) {
            System.err.println("[TCP] ERROR: In event handler: " + e.getMessage());
        }
    }

    private void send(ObjectNode cmd) {
        if (!connected.get()) {
            emit(new RequestError("NOT_CONNECTED", "Not connected to server"));
            return;
        }
        cmd.put("token", token);
        executor.submit(() -> {
            try {
                synchronized (writer) {
                    writer.write(cmd.toString());
                    writer.newLine();
                    writer.flush();
                }
            } catch (Exception e) {
                emit(new RequestError("SEND_FAILED", "Failed to send: " + e.getMessage()));
            }
        });
    }

    private void readLoop() {
        try {
            String line;
            while (connected.get() && (line = reader.readLine()) != null) {
                lastMessageTime.set(System.currentTimeMillis());
                try {
                    System.out.println("[TCP] Received:\n" + line);
                    handleMessage(mapper.readTree(line));
                } catch (Exception e) {
                    emit(new RequestError("PARSE_ERROR", "Failed to parse: " + e.getMessage()));
                }
            }
        } catch (Exception e) {
            if (connected.get()) {
                connected.set(false);
                authenticated.set(false);
                stopHeartbeat();
                emit(new Disconnected("Connection lost: " + e.getMessage()));
            }
        }
    }

    private void handleMessage(JsonNode json) {
        String type = getString(json, "type");
        
        ServerEvent event = switch (type) {
            // 连接状态
            case "CONNECTED" -> new Connected(getString(json, "message"));
            case "PONG", "HEARTBEAT" -> new Pong();
            case "PING" -> { ping(); yield new Pong(); }
            case "ERROR" -> new RequestError(getString(json, "code"), getString(json, "message"));
            
            // 重连状态
            case "RECONNECT_STATE" -> {
                authenticated.set(true);
                yield new Authenticated(parseReconnectState(json));
            }
            
            // Phase 1: 对局准备
            case "SESSION_CREATED" -> new SessionCreated(parsePendingSession(json));
            case "SESSION_INVITE" -> new SessionInvite(parsePendingSession(json), getString(json, "message"));
            case "INVITE_SENT" -> new InviteSent(getString(json, "target_username"));
            case "INVITATION_DECLINED" -> new InvitationDeclined(
                getString(json, "session_id"), getString(json, "declined_by"));
            case "INVITATION_AUTO_DECLINED" -> new InvitationAutoDeclined(
                getString(json, "session_id"), getString(json, "reason"));
            case "PLAYER_JOINED" -> new PlayerJoined(
                getString(json, "session_id"), 
                getString(json, "user_id"),
                getString(json, "username"));
            case "PLAYER_QUIT" -> new PlayerQuit(
                getString(json, "session_id"),
                getString(json, "user_id"), 
                getString(json, "username"));
            case "PLAYER_READY_SET" -> new PlayerReady(
                getString(json, "session_id"),
                getString(json, "user_id"),
                getString(json, "username"), true);
            case "PLAYER_READY_UNSET" -> new PlayerReady(
                getString(json, "session_id"),
                getString(json, "user_id"),
                getString(json, "username"), false);
            case "SESSION_CANCELLED", "SESSION_ABANDONED" -> new SessionCancelled(
                getString(json, "session_id"),
                getString(json, "cancelled_by"),
                getString(json, "message"));
                
            // Phase 2: 游戏进行
            case "GAME_START" -> new GameStart(parseGameSession(json), getString(json, "message"));
            case "MOVE" -> new Move(
                getString(json, "session_id"),
                getString(json, "player_id"),
                parseMove(json),
                getString(json, "fen_code"),
                getString(json, "current_side"),
                getInt(json, "move_count"),
                getBoolean(json, "is_check"),
                getString(json, "verdict"));
            case "UNDO" -> new Undo(
                getString(json, "session_id"),
                getString(json, "player_id"),
                getString(json, "fen_code"),
                getString(json, "current_side"),
                getInt(json, "move_count"),
                getInt(json, "undo_steps"));
            case "DRAW_REQUEST" -> new DrawRequest(
                getString(json, "session_id"),
                getString(json, "player_id"));
            case "DRAW_REPLY" -> new DrawReply(
                getString(json, "session_id"),
                getString(json, "player_id"),
                getBoolean(json, "accepted"),
                getString(json, "result"),
                getString(json, "message"));
            case "RESIGN" -> new Resign(
                getString(json, "session_id"),
                getString(json, "player_id"),
                getString(json, "winner_id"),
                getString(json, "result"),
                getString(json, "message"));
            case "GAME_END" -> new GameEnd(
                getString(json, "session_id"),
                getString(json, "winner_id"),
                getString(json, "result"),
                getString(json, "verdict"),
                getString(json, "message"));
            case "GAME_STATE" -> new GameState(parseGameSession(json));
            
            default -> {
                System.err.println("Unknown message type: " + type);
                yield null;
            }
        };
        
        if (event != null) emit(event);
    }

    // ==================== JSON 解析辅助方法 ====================

    private ReconnectState parseReconnectState(JsonNode json) {
        GameSessionInfo ongoing = json.has("ongoing_session") && !json.get("ongoing_session").isNull()
            ? parseGameSession(json.get("ongoing_session")) : null;
        PendingSessionInfo pending = json.has("pending_session") && !json.get("pending_session").isNull()
            ? parsePendingSession(json.get("pending_session")) : null;
        List<PendingSessionInfo> invitations = new ArrayList<>();
        if (json.has("invitations")) {
            for (JsonNode inv : json.get("invitations")) {
                invitations.add(parsePendingSession(inv));
            }
        }
        return new ReconnectState(ongoing, pending, List.copyOf(invitations));
    }

    private PendingSessionInfo parsePendingSession(JsonNode json) {
        return new PendingSessionInfo(
            getString(json, "session_id"),
            getString(json, "creator_id"),
            getString(json, "creator_username"),
            getString(json, "creator_side"),
            getString(json, "target_id"),
            getString(json, "target_username"),
            getString(json, "initial_layout", getString(json, "fen_code")),
            getBoolean(json, "is_timed"),
            getInt(json, "duration_per_side", getInt(json, "duration", 600)),
            getInt(json, "duration_per_move", 120),
            getBoolean(json, "creator_ready"),
            getBoolean(json, "target_ready")
        );
    }

    private GameSessionInfo parseGameSession(JsonNode json) {
        List<String> boardHistory = new ArrayList<>();
        if (json.has("board_history")) {
            for (JsonNode fen : json.get("board_history")) {
                boardHistory.add(fen.asText());
            }
        }
        List<MoveInfo> movesHistory = new ArrayList<>();
        if (json.has("moves_history")) {
            for (JsonNode m : json.get("moves_history")) {
                movesHistory.add(parseMove(m));
            }
        }
        return new GameSessionInfo(
            getString(json, "session_id"),
            getString(json, "red_player_id"),
            getString(json, "red_player_name", null),
            getString(json, "black_player_id"),
            getString(json, "black_player_name", null),
            getBoolean(json, "is_timed"),
            getInt(json, "duration_per_side"),
            getInt(json, "duration_per_move"),
            getBoolean(json, "is_red_first", true), // 默认红方先手
            getString(json, "current_side"),
            getString(json, "current_player_id"),
            getString(json, "fen_code"),
            getInt(json, "move_count"),
            List.copyOf(boardHistory),
            List.copyOf(movesHistory)
        );
    }

    private MoveInfo parseMove(JsonNode json) {
        return new MoveInfo(
            getInt(json, "from_x"),
            getInt(json, "from_y"),
            getInt(json, "to_x"),
            getInt(json, "to_y"),
            getString(json, "notation_chn"),
            getString(json, "notation_eng")
        );
    }

    // ==================== 心跳管理 ====================

    private void startHeartbeat() {
        heartbeatScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "TcpClient-Heartbeat");
            t.setDaemon(true);
            return t;
        });
        heartbeatScheduler.scheduleAtFixedRate(() -> {
            if (connected.get()) ping();
        }, HEARTBEAT_INTERVAL_MS, HEARTBEAT_INTERVAL_MS, TimeUnit.MILLISECONDS);
        
        heartbeatScheduler.scheduleAtFixedRate(() -> {
            if (connected.get() && System.currentTimeMillis() - lastMessageTime.get() > READ_TIMEOUT_MS) {
                connected.set(false);
                authenticated.set(false);
                stopHeartbeat();
                try { if (socket != null) socket.close(); } catch (Exception ignored) {}
                emit(new Disconnected("Connection timeout"));
            }
        }, READ_TIMEOUT_MS, READ_TIMEOUT_MS / 2, TimeUnit.MILLISECONDS);
    }

    private void stopHeartbeat() {
        if (heartbeatScheduler != null) {
            heartbeatScheduler.shutdownNow();
            heartbeatScheduler = null;
        }
    }

    // ==================== SSL 工具 ====================

    private java.net.Socket createTrustAllSocket(String host, int port) throws Exception {
        if (ServerConfig.USE_PLAINTEXT) {
            // 纯文本模式：直接返回普通 Socket
            return new java.net.Socket(host, port);
        }

        TrustManager[] trustAll = { new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] chain, String authType) {}
            public void checkServerTrusted(X509Certificate[] chain, String authType) {}
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        }};
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, trustAll, new SecureRandom());
        SSLSocket sslSocket = (SSLSocket) ctx.getSocketFactory().createSocket(host, port);

        // 禁用主机名验证（解决 "no subject alternative names present" 错误）
        SSLParameters sslParams = sslSocket.getSSLParameters();
        sslParams.setEndpointIdentificationAlgorithm(null);  // 禁用端点识别
        sslSocket.setSSLParameters(sslParams);

        sslSocket.startHandshake();
        return sslSocket;
    }

    // ==================== 测试入口 ====================

    public static void main(String[] args) throws Exception {
        // 简单的测试：连接并打印所有事件
        var client = new TcpClient(event -> {
            System.out.println("[EVENT] " + event);
            
            // 使用 pattern matching 处理特定事件
            switch (event) {
                case Authenticated auth -> {
                    System.out.println("  -> Has ongoing: " + auth.state().hasOngoingSession());
                    System.out.println("  -> Invitations: " + auth.state().invitations().size());
                }
                case RequestError err -> System.err.println("  -> Error: " + err.code() + ": " + err.message());
                case GameStart start -> System.out.println("  -> Game started: " + start.session().sessionId());
                default -> {}
            }
        });

        // 登录获取 token
        try (var https = new HttpsClient()) {
            var result = https.login("testuser", "Test123!");
            if (result instanceof HttpsClient.LoginResult.Success success) {
                System.out.println("Login successful, connecting...");
                client.connect(success.token());
                
                // 等待一会儿让连接建立
                Thread.sleep(5000);
                
                // 创建一个对局（默认红方先手）
                client.createPending(true, null, false, 600, 120, true);
                
                Thread.sleep(30000);
            } else {
                System.err.println("Login failed: " + result);
            }
        }
        
        client.close();
    }
}
