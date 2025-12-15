package client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.net.ssl.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import static server.JsonHelpers.*;

public class HttpsClient implements AutoCloseable {

    private static final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient;
    private final String baseUrl;
    private ClientUser currentUser;

    public sealed interface ApiResult permits RegisterResult, LoginResult, SessionsResult, SessionDetailResult {
        boolean success();
        String error();
        
        default boolean failed() { return !success(); }
    }

    public sealed interface RegisterResult extends ApiResult 
        permits RegisterResult.Success, RegisterResult.Failure {
        
        record Success(String userId, String message) implements RegisterResult {
            @Override public boolean success() { return true; }
            @Override public String error() { return null; }
            @Override public String toString() { return "RegisterResult.Success{userId=%s}".formatted(userId); }
        }
        
        record Failure(String error) implements RegisterResult {
            @Override public boolean success() { return false; }
            @Override public String toString() { return "RegisterResult.Failure{error=%s}".formatted(error); }
        }
    }

    public sealed interface LoginResult extends ApiResult 
        permits LoginResult.Success, LoginResult.Failure {
        
        record Success(String userId, String token) implements LoginResult {
            @Override public boolean success() { return true; }
            @Override public String error() { return null; }
            @Override public String toString() { return "LoginResult.Success{userId=%s}".formatted(userId); }
        }
        
        record Failure(String error) implements LoginResult {
            @Override public boolean success() { return false; }
            @Override public String toString() { return "LoginResult.Failure{error=%s}".formatted(error); }
        }
    }

    public sealed interface SessionsResult extends ApiResult 
        permits SessionsResult.Success, SessionsResult.Failure {
        
        record Success(int total, int start, int end, List<SessionSummary> sessions) implements SessionsResult {
            @Override public boolean success() { return true; }
            @Override public String error() { return null; }
            @Override public String toString() { 
                return "SessionsResult.Success{total=%d, count=%d}".formatted(total, sessions.size()); 
            }
        }
        
        record Failure(String error) implements SessionsResult {
            @Override public boolean success() { return false; }
            @Override public String toString() { return "SessionsResult.Failure{error=%s}".formatted(error); }
        }
    }

    public sealed interface SessionDetailResult extends ApiResult 
        permits SessionDetailResult.Success, SessionDetailResult.Failure {
        
        record Success(SessionSummary session, List<ActionRecord> actions, int actionCount) implements SessionDetailResult {
            @Override public boolean success() { return true; }
            @Override public String error() { return null; }
            @Override public String toString() { 
                return "SessionDetailResult.Success{actionCount=%d}".formatted(actionCount); 
            }
        }
        
        record Failure(String error) implements SessionDetailResult {
            @Override public boolean success() { return false; }
            @Override public String toString() { return "SessionDetailResult.Failure{error=%s}".formatted(error); }
        }
    }

    public record SessionSummary(
        String sessionId,
        String redPlayerId,
        String redPlayerName,
        String blackPlayerId,
        String blackPlayerName,
        boolean isRedFirst,
        String currentSide,
        String fenCode,
        String status,
        String createdAt,
        String endedAt
    ) {
        @Override
        public String toString() {
            return "Session{%s..., status=%s}".formatted(sessionId.substring(0, 8), status);
        }
    }

    public sealed interface ActionRecord permits ActionRecord.Init, ActionRecord.Move, ActionRecord.DrawReply, ActionRecord.Other {
        int actionId();
        int actionNumber();
        String playerId();
        String actionType();
        String timestamp();

        record Init(int actionId, int actionNumber, String playerId, String timestamp, String fenCode) implements ActionRecord {
            @Override public String actionType() { return "INIT"; }
            @Override public String toString() { return "Action{#%d, INIT}".formatted(actionNumber); }
        }

        record Move(int actionId, int actionNumber, String playerId, String timestamp,
                    int fromX, int fromY, int toX, int toY, 
                    String notationChn, String notationEng) implements ActionRecord {
            @Override public String actionType() { return "MOVE"; }
            @Override public String toString() { 
                return "Action{#%d, MOVE, %s}".formatted(actionNumber, notationChn != null ? notationChn : "(%d,%d)->(%d,%d)".formatted(fromX, fromY, toX, toY)); 
            }
        }

        record DrawReply(int actionId, int actionNumber, String playerId, String timestamp, boolean accepted) implements ActionRecord {
            @Override public String actionType() { return "DRAW_REPLY"; }
            @Override public String toString() { return "Action{#%d, DRAW_REPLY, accepted=%b}".formatted(actionNumber, accepted); }
        }

        record Other(int actionId, int actionNumber, String playerId, String actionType, String timestamp) implements ActionRecord {
            @Override public String toString() { return "Action{#%d, %s}".formatted(actionNumber, actionType); }
        }
    }

    public HttpsClient(String host, int port) {
        // IPv6 地址需要用方括号包裹
        String formattedHost = host.contains(":") ? "[" + host + "]" : host;
        String scheme = ServerConfig.USE_PLAINTEXT ? "http" : "https";
        this.baseUrl = scheme + "://" + formattedHost + ":" + port;
        if (ServerConfig.USE_PLAINTEXT) {
            // 纯文本模式：不使用 SSL
            this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        } else {
            this.httpClient = createTrustAllClient();
        }
    }
    public HttpsClient() {
        this("localhost", 8443);
    }
    public RegisterResult register(String username, String password) {
        return register(username, password, false);
    }
    public RegisterResult register(String username, String password, boolean isGuest) {
        var body = mapper.createObjectNode()
            .put("username", username)
            .put("password", password)
            .put("is_guest", isGuest);
        try {
            var response = postRequest("/register", body);
            
            if (getBoolean(response, "success")) {
                return new RegisterResult.Success(
                    getString(response, "user_id"),
                    getString(response, "message", "Registration successful")
                );
            } else {
                return new RegisterResult.Failure(getString(response, "error", "Unknown error"));
            }
        } catch (Exception e) {
            return new RegisterResult.Failure("Connection error: " + e.getMessage());
        }
    }
    public LoginResult login(String username, String password) {
        var body = mapper.createObjectNode()
            .put("username", username)
            .put("password", password);

        try {
            var response = postRequest("/login", body);
            
            if (getBoolean(response, "success")) {
                String token = getString(response, "token");
                String userId = getString(response, "user_id");
                
                // 保存当前用户信息
                currentUser = new ClientUser(UUID.fromString(userId), username, token);
                
                return new LoginResult.Success(userId, token);
            } else {
                return new LoginResult.Failure(getString(response, "error", "Unknown error"));
            }
        } catch (Exception e) {
            return new LoginResult.Failure("Connection error: " + e.getMessage());
        }
    }
    public SessionsResult getSessions(String opponentUsername, int start, int end) {
        if (!isLoggedIn()) {
            return new SessionsResult.Failure("Not logged in");
        }

        var body = mapper.createObjectNode()
            .put("token", currentUser.token())
            .put("start", start)
            .put("end", end);
        
        if (opponentUsername != null && !opponentUsername.isBlank()) {
            body.put("username", opponentUsername);
        }

        try {
            var response = postRequest("/sessions", body);
            
            if (getBoolean(response, "success")) {
                var sessionsArray = response.get("sessions");
                var sessions = new java.util.ArrayList<SessionSummary>(sessionsArray.size());
                for (var node : sessionsArray) {
                    sessions.add(parseSessionSummary(node));
                }
                
                return new SessionsResult.Success(
                    getInt(response, "total"),
                    getInt(response, "start"),
                    getInt(response, "end"),
                    List.copyOf(sessions)
                );
            } else {
                return new SessionsResult.Failure(getString(response, "error", "Unknown error"));
            }
        } catch (Exception e) {
            return new SessionsResult.Failure("Connection error: " + e.getMessage());
        }
    }

    public SessionsResult getSessions() {
        return getSessions(null, 0, 19);
    }

    public SessionDetailResult getSessionDetail(String sessionId) {
        if (!isLoggedIn()) {
            return new SessionDetailResult.Failure("Not logged in");
        }

        var body = mapper.createObjectNode()
            .put("token", currentUser.token())
            .put("session_id", sessionId);

        try {
            var response = postRequest("/session", body);
            
            if (getBoolean(response, "success")) {
                var sessionNode = response.get("session");
                var session = parseSessionSummary(sessionNode);

                var actionsArray = response.get("actions");
                var actions = new java.util.ArrayList<ActionRecord>(actionsArray.size());
                for (var node : actionsArray) {
                    actions.add(parseActionRecord(node));
                }

                return new SessionDetailResult.Success(
                    session,
                    List.copyOf(actions),
                    getInt(response, "action_count")
                );
            } else {
                return new SessionDetailResult.Failure(getString(response, "error", "Unknown error"));
            }
        } catch (Exception e) {
            return new SessionDetailResult.Failure("Connection error: " + e.getMessage());
        }
    }

    public boolean isLoggedIn() {
        return currentUser != null && currentUser.hasToken();
    }

    public ClientUser getCurrentUser() {
        return currentUser;
    }
    public void logout() {
        currentUser = null;
    }

    public String getToken() {
        return currentUser != null ? currentUser.token() : null;
    }

    @Override
    public void close() {
        logout();
    }
    private JsonNode postRequest(String endpoint, ObjectNode body) throws Exception {
        String jsonBody = mapper.writeValueAsString(body);
        
        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(baseUrl + endpoint))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
            .timeout(Duration.ofSeconds(30))
            .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        return mapper.readTree(response.body());
    }

    private static HttpClient createTrustAllClient() {
        try {
            TrustManager[] trustAllCerts = {
                new X509TrustManager() {
                    public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    public void checkClientTrusted(X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(X509Certificate[] certs, String authType) {}
                }
            };

            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustAllCerts, new SecureRandom());
            
            // 禁用主机名验证（解决 "no subject alternative names present" 错误）
            SSLParameters sslParams = new SSLParameters();
            // set to null to disable endpoint identification (reliable across JVMs)
            sslParams.setEndpointIdentificationAlgorithm(null);

            return HttpClient.newBuilder()
                .sslContext(sslContext)
                .sslParameters(sslParams)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        } catch (Exception e) {
            throw new RuntimeException("Failed to create trust-all SSL context", e);
        }
    }

    private SessionSummary parseSessionSummary(JsonNode node) {
        return new SessionSummary(
            getString(node, "session_id"),
            getString(node, "red_player_id", null),
            getString(node, "red_player_name", null),
            getString(node, "black_player_id", null),
            getString(node, "black_player_name", null),
            getBoolean(node, "is_red_first", true),
            getString(node, "current_side", null),
            getString(node, "fen_code", null),
            getString(node, "status", null),
            getString(node, "created_at", null),
            getString(node, "ended_at", null)
        );
    }

    private ActionRecord parseActionRecord(JsonNode node) {
    int actionId = getInt(node, "action_id");
    int actionNumber = getInt(node, "action_number");
    String playerId = getString(node, "player_id", null);
    String timestamp = getString(node, "timestamp", null);
    String actionType = getString(node, "action_type", null);

        return switch (actionType) {
            case "INIT" -> new ActionRecord.Init(
                actionId, actionNumber, playerId, timestamp,
                getString(node, "fen_code", null)
            );
            case "MOVE" -> new ActionRecord.Move(
                actionId, actionNumber, playerId, timestamp,
                getInt(node, "from_x"),
                getInt(node, "from_y"),
                getInt(node, "to_x"),
                getInt(node, "to_y"),
                getString(node, "notation_chn", null),
                getString(node, "notation_eng", null)
            );
            case "DRAW_REPLY" -> new ActionRecord.DrawReply(
                actionId, actionNumber, playerId, timestamp,
                getBoolean(node, "accepted")
            );
            default -> new ActionRecord.Other(actionId, actionNumber, playerId, actionType, timestamp);
        };
    }
}
