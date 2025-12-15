package server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.netty.buffer.Unpooled;
import io.netty.channel.*;
import io.netty.handler.codec.http.*;
import io.netty.util.CharsetUtil;
import server.ActionRepository.ActionRecord;
import server.SessionRepository.SessionRecord;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import static server.JsonHelpers.*;

@ChannelHandler.Sharable
public class HttpRequestHandler extends SimpleChannelInboundHandler<FullHttpRequest> {

    /* Entry */

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest request) {
        String uri = request.uri();
        HttpMethod method = request.method();

        if (method != HttpMethod.POST) {
            sendResponse(ctx, HttpResponseStatus.METHOD_NOT_ALLOWED,
                    error("只支持 POST 方法"));
            return;
        }

        String body = request.content().toString(StandardCharsets.UTF_8);
        System.out.println("[HTTP] Received " + uri + " request: \n" + body);
        JsonNode params;
        try {
            params = mapper.readTree(body);
        } catch (Exception e) {
            sendResponse(ctx, HttpResponseStatus.BAD_REQUEST,
                    error("无效的 JSON 格式"));
            return;
        }

        String response;
        HttpResponseStatus status;

        try {
            response = switch (uri) {
                case "/register" -> handleRegister(params);
                case "/login" -> handleLogin(params);
                case "/sessions" -> handleSessions(params);
                case "/session" -> handleSession(params);
                default -> error("未知接口");
            };
            status = response.contains("error") ? switch (uri) {
                case "/register" -> HttpResponseStatus.BAD_REQUEST;
                case "/sessions", "/session", "/login" -> HttpResponseStatus.UNAUTHORIZED;
                default -> HttpResponseStatus.NOT_FOUND;
            } : HttpResponseStatus.OK;
        } catch (Exception e) {
            e.printStackTrace();
            response = error("服务器内部错误: " + e.getMessage());
            status = HttpResponseStatus.INTERNAL_SERVER_ERROR;
        }

        sendResponse(ctx, status, response);
    }

    /* Utils */

    private static String error(String message) {
        return "{\"error\": \"" + message.replace("\"", "\\\"") + "\"}";
    }

    private static String preValidate(String username, String password) {
        if (username == null || password == null) {
            return error("需要用户名和密码");
        }
        var usernameValidation = User.isValidUsername(username);
        var passwordValidation = User.isValidPassword(password);
        if (usernameValidation != User.UsernameValidationResult.VALID) {
            return error(usernameValidation.prompt);
        }
        if (passwordValidation != User.PasswordValidationResult.VALID) {
            return error(passwordValidation.prompt);
        }
        return null;
    }

    /* Handlers */

    private String handleRegister(JsonNode params) throws Exception {
        String username = getString(params, "username");
        String password = getString(params, "password");
        boolean isGuest = getBoolean(params, "is_guest", false);
        String preValidationError = preValidate(username, password);
        if (preValidationError != null) {
            return preValidationError;
        }
        if (UserRepository.findByUsername(username) != null) {
            return error("用户名已存在");
        }

        User user = new User(username, password);
        if (user.isGuest() && !isGuest)
            return error("无法注册以“guest_”开头的游客账户。请更换用户名。");
        UserRepository.save(user);
        return String.format(
                "{\"success\": true, \"user_id\": \"%s\", \"message\": \"注册成功\"}",
                user.getUserID().toString());
    }

    private String handleLogin(JsonNode params) throws Exception {
        String username = getString(params, "username");
        String password = getString(params, "password");
        String preValidationError = preValidate(username, password);
        if (preValidationError != null) {
            return preValidationError;
        }
        User user = UserRepository.findByUsername(username);
        if (user == null) {
            return error("用户未找到");
        }

        Object result = user.verify(password);
        if (result instanceof Boolean && !(Boolean) result) {
            return error("密码错误");
        }

        String token = (String) result;
        UserRepository.updateToken(user.getUserID(), token);

        return String.format(
                "{\"success\": true, \"token\": \"%s\", \"user_id\": \"%s\"}",
                token, user.getUserID().toString());
    }

    private String handleSessions(JsonNode params) throws Exception {
        String token = getString(params, "token");
        User user = UserRepository.findByToken(token);
        if (user == null) {
            return error("无效或过期的 token");
        }

        String oppUsername = getString(params, "username"); // 可选，为 null 时不筛选
        int start = getInt(params, "start", 0);
        int end = getInt(params, "end", start + SessionRepository.MAX_SESSION_PER_QUERY - 1);

        start = Math.max(0, start);
        end = Math.min(end, start + SessionRepository.MAX_SESSION_PER_QUERY - 1);
        if (end < start)
            return error("end 不能小于 start");

        var page = SessionRepository.findSessionsByUser(
                user.getUserID(), oppUsername, start, end);
        var sessions = page.sessions();
        int total = page.total();

        ObjectNode root = mapper.createObjectNode();
        root.put("success", true);
        root.put("total", total);
        root.put("start", start);
        root.put("end", Math.min(end, start + sessions.size() - 1));

        ArrayNode sessionsArray = mapper.createArrayNode();
        for (SessionRecord rec : sessions)
            sessionsArray.add(rec.toJsonNode());
        root.set("sessions", sessionsArray);

        return mapper.writeValueAsString(root);
    }

    private String handleSession(JsonNode params) throws Exception {
        String token = getString(params, "token");
        User user = UserRepository.findByToken(token);
        if (user == null) {
            return error("无效或过期的 token");
        }

        String sessionIdStr = getString(params, "session_id");
        if (sessionIdStr == null) {
            return error("需要 session_id");
        }
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            return error("无效的 session_id 格式");
        }
        SessionRecord session = SessionRepository.findById(sessionId);
        if (session == null) {
            return error("未找到会话");
        }
        UUID userId = user.getUserID();
        if (!userId.equals(session.redPlayerId) && !userId.equals(session.blackPlayerId)) {
            return error("访问被拒绝：您不是此棋局的参与者。");
        }

        List<ActionRecord> actions = ActionRepository.findBySession(sessionId);
        ObjectNode root = mapper.createObjectNode();
        root.put("success", true);
        root.set("session", session.toJsonNode());
        ArrayNode actionsArray = mapper.createArrayNode();
        for (ActionRecord action : actions)
            actionsArray.add(action.toJsonNode());
        root.set("actions", actionsArray);
        root.put("action_count", actions.size());

        return mapper.writeValueAsString(root);
    }

    private static void sendResponse(ChannelHandlerContext ctx, HttpResponseStatus status, String content) {
        FullHttpResponse response = new DefaultFullHttpResponse(
                HttpVersion.HTTP_1_1, status,
                Unpooled.copiedBuffer(content, CharsetUtil.UTF_8));
        response.headers().set(HttpHeaderNames.CONTENT_TYPE, "application/json; charset=UTF-8");
        response.headers().set(HttpHeaderNames.CONTENT_LENGTH, response.content().readableBytes());
        response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);

        ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        cause.printStackTrace();
        ctx.close();
    }
}
