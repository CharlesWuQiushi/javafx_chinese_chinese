package server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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

@ChannelHandler.Sharable
public class HttpRequestHandler extends SimpleChannelInboundHandler<FullHttpRequest> {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest request) {
        String uri = request.uri();
        HttpMethod method = request.method();

        if (method != HttpMethod.POST) {
            sendResponse(ctx, HttpResponseStatus.METHOD_NOT_ALLOWED, 
                error("Only POST method is allowed"));
            return;
        }

        String body = request.content().toString(StandardCharsets.UTF_8);
        JsonNode params;
        try {
            params = objectMapper.readTree(body);
        } catch (Exception e) {
            sendResponse(ctx, HttpResponseStatus.BAD_REQUEST, 
                error("Invalid JSON format"));
            return;
        }

        String response;
        HttpResponseStatus status;

        try {
            switch (uri) {
                case "/register" -> {
                    response = handleRegister(params);
                    status = response.contains("error") ? 
                        HttpResponseStatus.BAD_REQUEST : HttpResponseStatus.OK;
                }
                case "/login" -> {
                    response = handleLogin(params);
                    status = response.contains("error") ? 
                        HttpResponseStatus.UNAUTHORIZED : HttpResponseStatus.OK;
                }
                case "/sessions" -> {
                    response = handleSessions(params);
                    status = response.contains("error") ? 
                        HttpResponseStatus.UNAUTHORIZED : HttpResponseStatus.OK;
                }
                case "/session" -> {
                    response = handleSession(params);
                    status = response.contains("error") ? 
                        HttpResponseStatus.UNAUTHORIZED : HttpResponseStatus.OK;
                }
                default -> {
                    response = error("Unknown endpoint");
                    status = HttpResponseStatus.NOT_FOUND;
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
            response = error("Internal server error: " + e.getMessage());
            status = HttpResponseStatus.INTERNAL_SERVER_ERROR;
        }

        sendResponse(ctx, status, response);
    }

    private static String error(String message) {
        return "{\"error\": \"" + message.replace("\"", "\\\"") + "\"}";
    }

    private static String getString(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return null;
        String value = child.asText();
        return value.isBlank() ? null : value;
    }
    private static int getInt(JsonNode node, String field, int defaultValue) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) return defaultValue;
        return child.asInt(defaultValue);
    }

    private String handleRegister(JsonNode params) throws Exception {
        String username = getString(params, "username");
        String password = getString(params, "password");

        if (username == null || password == null) {
            return error("username and password are required");
        }
        if (!User.isValidUsername(username)) {
            return error("username must be " + User.USERNAME_MIN_LENGTH + "-"
                + User.USERNAME_MAX_LENGTH + " characters and contain only letters, digits, '_' or '-'");
        }
        if (!User.isValidPassword(password)) {
            return error("password must be " + User.PASSWORD_MIN_LENGTH + "-"
                + User.PASSWORD_MAX_LENGTH + " characters and contain at least one uppercase letter, "
                + "one lowercase letter, and one digit");
        }
        if (UserRepository.findByUsername(username) != null) {
            return error("username already exists");
        }

        User user = new User(username, password);
        UserRepository.save(user);
        return String.format(
            "{\"success\": true, \"userId\": \"%s\", \"message\": \"Registration successful\"}",
            user.getUserID().toString()
        );
    }

    private String handleLogin(JsonNode params) throws Exception {
        String username = getString(params, "username");
        String password = getString(params, "password");

        if (username == null || password == null) {
            return error("username and password are required");
        }
        if (!User.isValidUsername(username)) {
            return error("invalid username format");
        }
        if (!User.isValidPassword(password)) {
            return error("invalid password format");
        }

        User user = UserRepository.findByUsername(username);
        if (user == null) {
            return error("user not found");
        }

        Object result = user.verify(password);
        if (result instanceof Boolean && !(Boolean) result) {
            return error("invalid password");
        }

        String token = (String) result;
        UserRepository.updateToken(user.getUserID(), token);

        return String.format(
            "{\"success\": true, \"token\": \"%s\", \"userId\": \"%s\"}",
            token, user.getUserID().toString()
        );
    }

    private String handleSessions(JsonNode params) throws Exception {
        String token = getString(params, "token");
        if (token == null) {
            return error("token is required");
        }
        User user = UserRepository.findByToken(token);
        if (user == null) {
            return error("invalid or expired token");
        }

        String oppUsername = getString(params, "username"); // 可选，为 null 时不筛选
        int start = getInt(params, "start", 0);
        int end = getInt(params, "end", SessionRepository.MAX_SESSION_PER_QUERY - 1);
        
        start = Math.max(0, start);
        end = Math.min(end, start + SessionRepository.MAX_SESSION_PER_QUERY - 1);
        if (end < start)
            return error("end must be not less than start");

        var sessions = SessionRepository.findSessionsByUser(
            user.getUserID(), oppUsername, start, end);
        int total = SessionRepository.countSessionsByUser(user.getUserID(), oppUsername);

        StringBuilder jB = new StringBuilder();
        jB.append("{\"success\": true, ");
        jB.append("\"total\": ").append(total).append(", ");
        jB.append("\"start\": ").append(start).append(", ");
        jB.append("\"end\": ").append(Math.min(end, start + sessions.size() - 1)).append(", ");
        jB.append("\"sessions\": [");

        for (int i = 0; i < sessions.size(); i++) {
            if (i > 0) jB.append(", ");
            jB.append(sessions.get(i).toJson());
        }

        jB.append("]}");
        return jB.toString();
    }

    private String handleSession(JsonNode params) throws Exception {
        String token = getString(params, "token");
        String sessionIdStr = getString(params, "session_id");

        if (token == null) {
            return error("token is required");
        }
        if (sessionIdStr == null) {
            return error("session_id is required");
        }

        User user = UserRepository.findByToken(token);
        if (user == null) {
            return error("invalid or expired token");
        }
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            return error("invalid session_id format");
        }
        SessionRecord session = SessionRepository.findById(sessionId);
        if (session == null) {
            return error("session not found");
        }
        UUID userId = user.getUserID();
        if (!userId.equals(session.redPlayerId) && !userId.equals(session.blackPlayerId)) {
            return error("access denied: you are not a participant of this session");
        }

        List<ActionRecord> actions = ActionRepository.findBySession(sessionId);
        ObjectNode root = objectMapper.createObjectNode();
        root.put("success", true);

        // Session 详情
        ObjectNode sNode = objectMapper.createObjectNode();
        sNode.put("sessionId", session.sessionId.toString());
        sNode.put("redPlayerId", session.redPlayerId != null ? session.redPlayerId.toString() : null);
        sNode.put("blackPlayerId", session.blackPlayerId != null ? session.blackPlayerId.toString() : null);
        sNode.put("currentSide", session.currentSide);
        sNode.put("fenCode", session.fenCode);
        sNode.put("status", session.status);
        sNode.put("createdAt", session.createdAt != null ? session.createdAt.toString() : null);
        sNode.put("endedAt", session.endedAt != null ? session.endedAt.toString() : null);
        root.set("session", sNode);

        // Actions 列表
        ArrayNode actionsArray = objectMapper.createArrayNode();
        for (ActionRecord action : actions) {
            ObjectNode aNode = objectMapper.createObjectNode();
            aNode.put("actionId", action.actionId);
            aNode.put("actionNumber", action.actionNumber);
            aNode.put("playerId", action.playerId != null ? action.playerId.toString() : null);
            aNode.put("actionType", action.actionType.name());
            aNode.put("timestamp", action.timestamp != null ? action.timestamp.toString() : null);

            switch (action.actionType) {
                case INIT -> {
                    aNode.put("fenCode", action.fenCode);
                }
                case MOVE -> {
                    aNode.put("fromX", action.fromX);
                    aNode.put("fromY", action.fromY);
                    aNode.put("toX", action.toX);
                    aNode.put("toY", action.toY);
                    aNode.put("notationChn", action.notationChn);
                    aNode.put("notationEng", action.notationEng);
                }
                case DRAW_REPLY -> {
                    aNode.put("accepted", action.accepted);
                }
                default -> {}
            }
            actionsArray.add(aNode);
        }
        root.set("actions", actionsArray);
        root.put("actionCount", actions.size());

        return objectMapper.writeValueAsString(root);
    }

    private static void sendResponse(ChannelHandlerContext ctx, HttpResponseStatus status, String content) {
        FullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1, status,
            Unpooled.copiedBuffer(content, CharsetUtil.UTF_8)
        );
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
