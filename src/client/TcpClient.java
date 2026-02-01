package client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static server.JsonHelpers.*;

public class TcpClient implements AutoCloseable {

    private static final long HEARTBEAT_INTERVAL_MS = 15_000;
    private static final long READ_TIMEOUT_MS = 45_000;

    public sealed interface ServerEvent {
        sealed interface ConnectionEvent extends ServerEvent {}
        sealed interface PendingEvent extends ServerEvent {}
        sealed interface GameEvent extends ServerEvent {}
    }

    public record Connected(String message) implements ServerEvent.ConnectionEvent {}
    public record Authenticated(ReconnectState state) implements ServerEvent.ConnectionEvent {}
    public record Kicked(String reason) implements ServerEvent.ConnectionEvent {}
    public record Disconnected(String reason) implements ServerEvent.ConnectionEvent {}
    public record RequestError(String code, String message) implements ServerEvent.ConnectionEvent {}
    public record Pong() implements ServerEvent.ConnectionEvent {}

    public record SessionCreated(PendingSessionInfo session) implements ServerEvent.PendingEvent {}
    public record SessionInvite(PendingSessionInfo session, String message) implements ServerEvent.PendingEvent {}
    public record InviteSent(String targetUsername) implements ServerEvent.PendingEvent {}
    public record InvitationDeclined(String sessionId, String declinedBy) implements ServerEvent.PendingEvent {}
    public record InvitationAutoDeclined(String sessionId, String reason) implements ServerEvent.PendingEvent {}
    public record PlayerJoined(String sessionId, String userId, String username) implements ServerEvent.PendingEvent {}
    public record PlayerQuit(String sessionId, String userId, String username) implements ServerEvent.PendingEvent {}
    public record PlayerReady(String sessionId, String userId, String username, boolean ready) implements ServerEvent.PendingEvent {}
    public record SessionCancelled(String sessionId, String cancelledBy, String message) implements ServerEvent.PendingEvent {}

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

    public record ReconnectState(
        GameSessionInfo ongoingSession,
        PendingSessionInfo pendingSession,
        List<PendingSessionInfo> invitations
    ) {
        public boolean hasOngoingSession() { return ongoingSession != null; }
        public boolean hasPendingSession() { return pendingSession != null; }
    }

    public record PendingSessionInfo(
        String sessionId,
        String creatorId,
        String creatorUsername,
        String creatorSide,
        String targetId,
        String targetUsername,
        String fenCode,
        boolean isTimed,
        int durationPerSide,
        int durationPerMove,
        boolean creatorReady,
        boolean targetReady
    ) {
        public boolean isTargetJoined() { return targetId != null; }
    }

    public record GameSessionInfo(
        String sessionId,
        String redPlayerId,
        String redPlayerName,
        String blackPlayerId,
        String blackPlayerName,
        boolean isTimed,
        int durationPerSide,
        int durationPerMove,
        boolean isRedFirst,
        String currentSide,
        String currentPlayerId,
        String fenCode,
        int moveCount,
        List<String> boardHistory,
        List<MoveInfo> movesHistory
    ) {}

    public record MoveInfo(
        int fromX, int fromY,
        int toX, int toY,
        String notationChn,
        String notationEng
    ) {}

    public interface EventHandler {
        void onEvent(ServerEvent event);
    }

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

    public TcpClient(String host, int port, EventHandler handler) {
        this.host = host;
        this.port = port;
        this.handler = handler;
    }

    public TcpClient(EventHandler handler) {
        this(ServerConfig.getHost(), ServerConfig.getTcpPort(), handler);
    }
    public void connect(String token) {
        if (connected.get()) {
            emit(new RequestError("ALREADY_CONNECTED", "已连接到服务器"));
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
                emit(new RequestError("CONNECTION_FAILED", "连接失败：" + e.getMessage()));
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
        emit(new Disconnected("客户端已断开"));
    }

    public boolean isConnected() { return connected.get(); }
    public boolean isAuthenticated() { return authenticated.get(); }

    @Override
    public void close() {
        disconnect();
        executor.shutdown();
    }
    
    /*
        PHASE 1: Pending Sessions
    */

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
 
    public void createPending() {
        createPending(true, null, true, 900, 120, true);
    }

    public void invite(String sessionId, String targetUsername) {
        send(mapper.createObjectNode()
            .put("command", "INVITE")
            .put("session_id", sessionId)
            .put("target_username", targetUsername));
    }

    public void joinPending(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "JOIN_PENDING")
            .put("session_id", sessionId));
    }

    public void declineInvitation(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "DECLINE_INVITATION")
            .put("session_id", sessionId));
    }

    public void quitPending(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "QUIT_PENDING")
            .put("session_id", sessionId));
    }

    public void abandonPending(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "ABANDON_PENDING")
            .put("session_id", sessionId));
    }

    public void setReady(String sessionId, boolean ready) {
        send(mapper.createObjectNode()
            .put("command", ready ? "READY_SET" : "READY_UNSET")
            .put("session_id", sessionId));
    }
    
    /*
        PHASE 2: Game Sessions
    */
    public void move(String sessionId, int fromX, int fromY, int toX, int toY) {
        send(mapper.createObjectNode()
            .put("command", "MOVE")
            .put("session_id", sessionId)
            .put("from_x", fromX).put("from_y", fromY)
            .put("to_x", toX).put("to_y", toY));
    }
    public void undo(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "UNDO")
            .put("session_id", sessionId));
    }
    public void requestDraw(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "DRAW_REQUEST")
            .put("session_id", sessionId));
    }
    public void replyDraw(String sessionId, boolean accept) {
        send(mapper.createObjectNode()
            .put("command", "DRAW_REPLY")
            .put("session_id", sessionId)
            .put("accepted", accept));
    }
    public void resign(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "RESIGN")
            .put("session_id", sessionId));
    }
    public void getState(String sessionId) {
        send(mapper.createObjectNode()
            .put("command", "GET_STATE")
            .put("session_id", sessionId));
    }

    public void ping() {
        send(mapper.createObjectNode().put("command", "PING"));
    }
    
    /* Internal Helpers */
    
    private void emit(ServerEvent event) {
        try {
            handler.onEvent(event);
        } catch (Exception e) {
            System.err.println("[TCP] 事件处理器错误：" + e.getMessage());
        }
    }

    private void send(ObjectNode cmd) {
        if (!connected.get()) {
            emit(new RequestError("NOT_CONNECTED", "未连接到服务器"));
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
                emit(new RequestError("SEND_FAILED", "发送失败：" + e.getMessage()));
            }
        });
    }

    private void readLoop() {
        try {
            String line;
            while (connected.get() && (line = reader.readLine()) != null) {
                lastMessageTime.set(System.currentTimeMillis());
                try {
                    System.out.println("[TCP] 接收：\n" + line);
                    handleMessage(mapper.readTree(line));
                } catch (Exception e) {
                    emit(new RequestError("PARSE_ERROR", "解析失败：" + e.getMessage()));
                }
            }
        } catch (Exception e) {
            if (connected.get()) {
                connected.set(false);
                authenticated.set(false);
                stopHeartbeat();
                emit(new Disconnected("连接丢失：" + e.getMessage()));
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
            
            // Phase 1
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
                
            // Phase 2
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
                System.err.println("未知消息类型：" + type);
                yield null;
            }
        };
        
        if (event != null) emit(event);
    }

    private ReconnectState parseReconnectState(JsonNode json) {
        GameSessionInfo ongoing = json.has("ongoing_session") && !json.get("ongoing_session").isNull()
            ? parseGameSession(json.get("ongoing_session")) : null;
        PendingSessionInfo pending = json.has("pending_session") && !json.get("pending_session").isNull()
            ? parsePendingSession(json.get("pending_session")) : null;
        List<PendingSessionInfo> invitations = new ArrayList<>();
        if (json.has("invitations"))
            for (JsonNode inv : json.get("invitations"))
                invitations.add(parsePendingSession(inv));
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
            getInt(json, "duration_per_side", getInt(json, "duration", 900)),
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
            getBoolean(json, "is_red_first", true),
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
                emit(new Disconnected("连接超时"));
            }
        }, READ_TIMEOUT_MS, READ_TIMEOUT_MS / 2, TimeUnit.MILLISECONDS);
    }

    private void stopHeartbeat() {
        if (heartbeatScheduler != null) {
            heartbeatScheduler.shutdownNow();
            heartbeatScheduler = null;
        }
    }

    private java.net.Socket createTrustAllSocket(String host, int port) throws Exception {
        return new java.net.Socket(host, port);
    }
}
