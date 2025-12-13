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

/**
 * HTTPS 客户端
 * 用于与服务器进行 HTTPS 通信（注册、登录、查询对局等）
 * 使用 Java 25 现代特性：sealed interface、record、模式匹配
 */
public class HttpsClient implements AutoCloseable {

    private static final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient;
    private final String baseUrl;

    // 当前登录用户信息
    private ClientUser currentUser;

    // ==================== Sealed Result Types ====================

    /**
     * API 结果的密封接口 - 所有 API 结果都实现此接口
     */
    public sealed interface ApiResult permits RegisterResult, LoginResult, SessionsResult, SessionDetailResult {
        boolean success();
        String error();
        
        default boolean failed() { return !success(); }
    }

    /** 注册结果 */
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

    /** 登录结果 */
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

    /** 对局列表结果 */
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

    /** 对局详情结果 */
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

    // ==================== Data Records ====================

    /** 对局摘要 */
    public record SessionSummary(
        String sessionId,
        String redPlayerId,
        String blackPlayerId,
        String currentSide,
        String fenCode,
        String status,
        String createdAt,
        String endedAt
    ) {
        /** 简化构造器（无 fenCode 和 endedAt） */
        public SessionSummary(String sessionId, String redPlayerId, String blackPlayerId,
                              String currentSide, String status, String createdAt) {
            this(sessionId, redPlayerId, blackPlayerId, currentSide, null, status, createdAt, null);
        }

        /** 带 fenCode 和 endedAt 的完整构造器 */
        public SessionSummary withDetails(String fenCode, String endedAt) {
            return new SessionSummary(sessionId, redPlayerId, blackPlayerId, currentSide, fenCode, status, createdAt, endedAt);
        }

        @Override
        public String toString() {
            return "Session{%s..., status=%s}".formatted(sessionId.substring(0, 8), status);
        }
    }

    /** 行动记录 - 使用密封接口表示不同类型 */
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

    // ==================== 构造器 ====================

    /**
     * 创建 HTTPS 客户端
     * @param host 服务器地址
     * @param port 服务器端口
     */
    public HttpsClient(String host, int port) {
        this.baseUrl = "https://" + host + ":" + port;
        this.httpClient = createTrustAllClient();
    }

    /**
     * 使用默认配置创建客户端 (localhost:8443)
     */
    public HttpsClient() {
        this("localhost", 8443);
    }

    // ==================== API 方法 ====================

    /**
     * 用户注册
     * @param username 用户名 (3-20字符，字母/数字/_/-)
     * @param password 密码 (6-64字符，需含大小写字母、数字、特殊字符)
     * @return 注册结果
     */
    public RegisterResult register(String username, String password) {
        var body = mapper.createObjectNode()
            .put("username", username)
            .put("password", password);

        try {
            var response = postRequest("/register", body);
            
            if (response.path("success").asBoolean()) {
                return new RegisterResult.Success(
                    response.path("userId").asText(),
                    response.path("message").asText("Registration successful")
                );
            } else {
                return new RegisterResult.Failure(response.path("error").asText("Unknown error"));
            }
        } catch (Exception e) {
            return new RegisterResult.Failure("Connection error: " + e.getMessage());
        }
    }

    /**
     * 用户登录
     * @param username 用户名
     * @param password 密码
     * @return 登录结果
     */
    public LoginResult login(String username, String password) {
        var body = mapper.createObjectNode()
            .put("username", username)
            .put("password", password);

        try {
            var response = postRequest("/login", body);
            
            if (response.path("success").asBoolean()) {
                String token = response.path("token").asText();
                String userId = response.path("userId").asText();
                
                // 保存当前用户信息
                currentUser = new ClientUser(UUID.fromString(userId), username, token);
                
                return new LoginResult.Success(userId, token);
            } else {
                return new LoginResult.Failure(response.path("error").asText("Unknown error"));
            }
        } catch (Exception e) {
            return new LoginResult.Failure("Connection error: " + e.getMessage());
        }
    }

    /**
     * 查询对局列表
     * @param opponentUsername 对手用户名 (可选，null 表示查询所有)
     * @param start 起始索引 (0-based)
     * @param end 结束索引 (inclusive)
     * @return 对局列表结果
     */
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
            
            if (response.path("success").asBoolean()) {
                var sessionsArray = response.path("sessions");
                var sessions = new java.util.ArrayList<SessionSummary>(sessionsArray.size());
                for (var node : sessionsArray) {
                    sessions.add(parseSessionSummary(node));
                }
                
                return new SessionsResult.Success(
                    response.path("total").asInt(),
                    response.path("start").asInt(),
                    response.path("end").asInt(),
                    List.copyOf(sessions)
                );
            } else {
                return new SessionsResult.Failure(response.path("error").asText("Unknown error"));
            }
        } catch (Exception e) {
            return new SessionsResult.Failure("Connection error: " + e.getMessage());
        }
    }

    /**
     * 查询对局列表（使用默认分页）
     */
    public SessionsResult getSessions() {
        return getSessions(null, 0, 19);
    }

    /**
     * 查询对局详情
     * @param sessionId 对局 ID
     * @return 对局详情结果
     */
    public SessionDetailResult getSessionDetail(String sessionId) {
        if (!isLoggedIn()) {
            return new SessionDetailResult.Failure("Not logged in");
        }

        var body = mapper.createObjectNode()
            .put("token", currentUser.token())
            .put("session_id", sessionId);

        try {
            var response = postRequest("/session", body);
            
            if (response.path("success").asBoolean()) {
                var sessionNode = response.path("session");
                var session = parseSessionSummary(sessionNode).withDetails(
                    sessionNode.path("fenCode").asText(null),
                    sessionNode.has("endedAt") && !sessionNode.get("endedAt").isNull() 
                        ? sessionNode.get("endedAt").asText() : null
                );
                
                var actionsArray = response.path("actions");
                var actions = new java.util.ArrayList<ActionRecord>(actionsArray.size());
                for (var node : actionsArray) {
                    actions.add(parseActionRecord(node));
                }
                
                return new SessionDetailResult.Success(
                    session,
                    List.copyOf(actions),
                    response.path("actionCount").asInt()
                );
            } else {
                return new SessionDetailResult.Failure(response.path("error").asText("Unknown error"));
            }
        } catch (Exception e) {
            return new SessionDetailResult.Failure("Connection error: " + e.getMessage());
        }
    }

    // ==================== 辅助方法 ====================

    /**
     * 检查是否已登录
     */
    public boolean isLoggedIn() {
        return currentUser != null && currentUser.hasToken();
    }

    /**
     * 获取当前登录用户
     */
    public ClientUser getCurrentUser() {
        return currentUser;
    }

    /**
     * 登出
     */
    public void logout() {
        currentUser = null;
    }

    /**
     * 获取当前 token
     */
    public String getToken() {
        return currentUser != null ? currentUser.token() : null;
    }

    @Override
    public void close() {
        logout();
    }

    // ==================== 内部方法 ====================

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

    /**
     * 创建信任所有证书的 HttpClient（用于自签名证书）
     */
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

            return HttpClient.newBuilder()
                .sslContext(sslContext)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        } catch (Exception e) {
            throw new RuntimeException("Failed to create trust-all SSL context", e);
        }
    }

    private SessionSummary parseSessionSummary(JsonNode node) {
        return new SessionSummary(
            node.path("sessionId").asText(),
            node.path("redPlayerId").asText(null),
            node.path("blackPlayerId").asText(null),
            node.path("currentSide").asText(null),
            node.path("status").asText(null),
            node.path("createdAt").asText(null)
        );
    }

    private ActionRecord parseActionRecord(JsonNode node) {
        int actionId = node.path("actionId").asInt();
        int actionNumber = node.path("actionNumber").asInt();
        String playerId = node.path("playerId").asText(null);
        String timestamp = node.path("timestamp").asText(null);
        String actionType = node.path("actionType").asText();

        return switch (actionType) {
            case "INIT" -> new ActionRecord.Init(
                actionId, actionNumber, playerId, timestamp,
                node.path("fenCode").asText(null)
            );
            case "MOVE" -> new ActionRecord.Move(
                actionId, actionNumber, playerId, timestamp,
                node.path("fromX").asInt(),
                node.path("fromY").asInt(),
                node.path("toX").asInt(),
                node.path("toY").asInt(),
                node.path("notationChn").asText(null),
                node.path("notationEng").asText(null)
            );
            case "DRAW_REPLY" -> new ActionRecord.DrawReply(
                actionId, actionNumber, playerId, timestamp,
                node.path("accepted").asBoolean()
            );
            default -> new ActionRecord.Other(actionId, actionNumber, playerId, actionType, timestamp);
        };
    }

    // ==================== 测试入口 ====================

    public static void main(String[] args) {
        try (var client = new HttpsClient()) {
        
            // 测试注册
            System.out.println("=== Testing Register ===");
            var regResult = client.register("testuser", "Test123!");
            System.out.println(regResult);
        
            // 测试登录
            System.out.println("\n=== Testing Login ===");
            var loginResult = client.login("testuser", "Test123!");
            System.out.println(loginResult);
        
            // 使用模式匹配处理结果
            if (loginResult instanceof LoginResult.Success success) {
                System.out.println("Token: " + success.token());
            
                // 测试查询对局列表
                System.out.println("\n=== Testing Get Sessions ===");
                var sessionsResult = client.getSessions();
                System.out.println(sessionsResult);
            
                if (sessionsResult instanceof SessionsResult.Success sessionsSuccess 
                    && !sessionsSuccess.sessions().isEmpty()) {
                
                    var firstSession = sessionsSuccess.sessions().getFirst();
                
                    // 测试查询对局详情
                    System.out.println("\n=== Testing Get Session Detail ===");
                    var detailResult = client.getSessionDetail(firstSession.sessionId());
                    System.out.println(detailResult);
                
                    if (detailResult instanceof SessionDetailResult.Success detailSuccess) {
                        System.out.println("Actions:");
                        for (var action : detailSuccess.actions()) {
                            // 使用模式匹配处理不同类型的 Action
                            switch (action) {
                                case ActionRecord.Init init -> 
                                    System.out.println("  INIT: fenCode=" + init.fenCode());
                                case ActionRecord.Move move -> 
                                    System.out.println("  MOVE: " + move.notationChn());
                                case ActionRecord.DrawReply reply -> 
                                    System.out.println("  DRAW_REPLY: accepted=" + reply.accepted());
                                case ActionRecord.Other other -> 
                                    System.out.println("  " + other.actionType());
                            }
                        }
                    }
                }
            } else if (loginResult instanceof LoginResult.Failure failure) {
                System.err.println("Login failed: " + failure.error());
            }
        }
    }
}
