package server;

import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.net.InetSocketAddress;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

/**
 * 简单的 HTTP API 服务器（用于注册/登录/创建 session）。
 * 注意：该示例不实现 HTTPS；在生产环境请用 TLS 或反向代理。
 */
public class HttpApiServer {
    private final int port;
    private HttpServer server;

    public HttpApiServer(int port) {
        this.port = port;
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/register", new RegisterHandler());
        server.createContext("/login", new LoginHandler());
        server.createContext("/create_session", new CreateSessionHandler());
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        server.start();
        System.out.println("HTTP API server listening on " + port);
    }

    static class RegisterHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange ex) throws IOException {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                ex.sendResponseHeaders(405, -1);
                return;
            }
            String body = readAll(ex.getRequestBody());
            Map<String, String> params = Util.parseForm(body);
            String username = params.get("username");
            String nickname = params.getOrDefault("nickname", username);
            String password = params.get("password");
            boolean ok = AuthService.register(username, nickname, password);
            String resp = ok ? "{" + "\"ok\":true" + "}" : "{" + "\"ok\":false" + "}";
            sendJson(ex, resp);
        }
    }

    static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange ex) throws IOException {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                ex.sendResponseHeaders(405, -1);
                return;
            }
            String body = readAll(ex.getRequestBody());
            Map<String, String> params = Util.parseForm(body);
            String username = params.get("username");
            String password = params.get("password");
            String token = AuthService.login(username, password);
            String resp;
            if (token != null) {
                resp = "{" + "\"ok\":true,\"token\":\"" + token + "\"}";
            } else {
                resp = "{" + "\"ok\":false" + "}";
            }
            sendJson(ex, resp);
        }
    }

    static class CreateSessionHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange ex) throws IOException {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) {
                ex.sendResponseHeaders(405, -1);
                return;
            }
            String token = getAuthToken(ex);
            if (token == null) { ex.sendResponseHeaders(401, -1); return; }
            java.util.UUID uid = AuthService.uuidOfToken(token);
            if (uid == null) { ex.sendResponseHeaders(401, -1); return; }
            String body = readAll(ex.getRequestBody());
            Map<String, String> params = Util.parseForm(body);
            String opp = params.get("opponent_uuid");
            java.util.UUID oppUuid = null;
            if (opp != null && !opp.isEmpty()) oppUuid = UUID.fromString(opp);
            session.Session s = session.SessionManager.createSession(uid, oppUuid);
            String resp = "{" + "\"ok\":true,\"session_id\":\"" + s.getSessionID().toString() + "\"}";
            sendJson(ex, resp);
        }
    }

    private static String getAuthToken(HttpExchange ex) {
        String auth = ex.getRequestHeaders().getFirst("Authorization");
        if (auth == null) return null;
        if (auth.startsWith("Bearer ")) return auth.substring(7).trim();
        return null;
    }

    private static void sendJson(HttpExchange ex, String body) throws IOException {
        byte[] data = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(200, data.length);
        try (OutputStream os = ex.getResponseBody()) { os.write(data); }
    }

    private static String readAll(InputStream in) throws IOException {
        return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
}
