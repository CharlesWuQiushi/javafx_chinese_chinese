package server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import core.*;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import session.*;

import java.util.UUID;

/**
 * TCP 命令处理器
 * 处理对局创建和游戏操作
 */
public class TcpCommandHandler extends SimpleChannelInboundHandler<String> {

    private static final ObjectMapper mapper = new ObjectMapper();

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        System.out.println("Client connected: " + ctx.channel().remoteAddress());
        sendResponse(ctx, "CONNECTED", "Welcome to Chinese Chess Server. Please authenticate with token.");
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        System.out.println("Client disconnected: " + ctx.channel().remoteAddress());
        ConnectionRegistry.unregisterUser(ctx.channel());
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, String msg) {
        try {
            JsonNode json = mapper.readTree(msg.trim());
            String command = json.has("command") ? json.get("command").asText() : "";
            String token = json.has("token") ? json.get("token").asText() : null;

            // 每个指令都需要验证 token
            if (token == null || token.isBlank()) {
                sendError(ctx, "TOKEN_REQUIRED", "Token is required for all commands");
                return;
            }

            User user = UserRepository.findByToken(token);
            if (user == null) {
                sendError(ctx, "INVALID_TOKEN", "Invalid or expired token");
                return;
            }

            // 注册/更新用户连接
            ConnectionRegistry.registerUser(user.getUserID(), ctx.channel());

            // 分发命令
            switch (command.toUpperCase()) {
                // Phase 1: Session Setup
                case "CREATE_SESSION" -> handleCreateSession(ctx, json, user);
                case "JOIN_SESSION" -> handleJoinSession(ctx, json, user);
                case "READY" -> handleReady(ctx, json, user);
                case "CANCEL_SESSION" -> handleCancelSession(ctx, json, user);
                
                // Phase 2: Gameplay
                case "MOVE" -> handleMove(ctx, json, user);
                case "UNDO" -> handleUndo(ctx, json, user);
                case "DRAW_REQUEST" -> handleDrawRequest(ctx, json, user);
                case "DRAW_REPLY" -> handleDrawReply(ctx, json, user);
                case "RESIGN" -> handleResign(ctx, json, user);
                
                // Utility
                case "PING" -> sendResponse(ctx, "PONG", null);
                case "GET_STATE" -> handleGetState(ctx, json, user);
                
                default -> sendError(ctx, "UNKNOWN_COMMAND", "Unknown command: " + command);
            }

        } catch (Exception e) {
            e.printStackTrace();
            sendError(ctx, "PARSE_ERROR", "Failed to parse command: " + e.getMessage());
        }
    }

    // ==================== Phase 1: Session Setup ====================

    /**
     * 创建对局请求
     * 参数: target_username, is_red (true/false), fen_code (可选), is_timed, duration (秒)
     */
    private void handleCreateSession(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String targetUsername = json.has("target_username") ? json.get("target_username").asText() : null;
        boolean isRed = json.has("is_red") && json.get("is_red").asBoolean();
        String fenCodeStr = json.has("fen_code") ? json.get("fen_code").asText() : null;
        boolean isTimed = json.has("is_timed") && json.get("is_timed").asBoolean();
        int duration = json.has("duration") ? json.get("duration").asInt() : 600; // 默认10分钟

        if (targetUsername == null || targetUsername.isBlank()) {
            sendError(ctx, "INVALID_PARAMS", "target_username is required");
            return;
        }

        // 检查目标用户是否存在
        User targetUser = UserRepository.findByUsername(targetUsername);
        if (targetUser == null) {
            sendError(ctx, "USER_NOT_FOUND", "Target user not found: " + targetUsername);
            return;
        }

        // 不能和自己对战
        if (targetUser.getUserID().equals(user.getUserID())) {
            sendError(ctx, "INVALID_TARGET", "Cannot create session with yourself");
            return;
        }

        // 解析 FEN 码
        FENCode fenCode = null;
        if (fenCodeStr != null && !fenCodeStr.isBlank()) {
            try {
                fenCode = new FENCode(fenCodeStr);
            } catch (IllegalArgumentException e) {
                sendError(ctx, "INVALID_FEN", "Invalid FEN code: " + e.getMessage());
                return;
            }
        }

        // 创建待确认的 Session
        PendingSession pending = PendingSession.create(
            user.getUserID(), user.username, targetUsername,
            isRed, fenCode, isTimed, duration
        );

        // 通知创建者
        ObjectNode response = mapper.createObjectNode();
        response.put("type", "SESSION_CREATED");
        response.put("session_id", pending.sessionId.toString());
        response.put("target_username", targetUsername);
        response.put("is_red", isRed);
        response.put("is_timed", isTimed);
        response.put("duration", duration);
        response.put("message", "Waiting for " + targetUsername + " to join");
        sendJson(ctx, response);

        // 如果目标用户在线，通知他有邀请
        if (ConnectionRegistry.isUserOnline(targetUser.getUserID())) {
            ObjectNode invite = mapper.createObjectNode();
            invite.put("type", "SESSION_INVITE");
            invite.put("session_id", pending.sessionId.toString());
            invite.put("from_username", user.username);
            invite.put("your_side", isRed ? "BLACK" : "RED");
            invite.put("is_timed", isTimed);
            invite.put("duration", duration);
            if (fenCodeStr != null) {
                invite.put("fen_code", fenCodeStr);
            }
            ConnectionRegistry.sendToUser(targetUser.getUserID(), invite.toString());
        }
    }

    /**
     * 加入对局
     * 参数: session_id
     */
    private void handleJoinSession(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = json.has("session_id") ? json.get("session_id").asText() : null;
        
        if (sessionIdStr == null) {
            sendError(ctx, "INVALID_PARAMS", "session_id is required");
            return;
        }

        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        PendingSession pending = PendingSession.get(sessionId);
        if (pending == null) {
            sendError(ctx, "SESSION_NOT_FOUND", "Session not found or expired");
            return;
        }

        // 检查是否是目标用户
        if (!pending.targetUsername.equals(user.username)) {
            sendError(ctx, "ACCESS_DENIED", "You are not invited to this session");
            return;
        }

        // 设置目标用户 ID
        pending.targetId = user.getUserID();

        // 将双方加入 Session 连接组
        ConnectionRegistry.joinSession(sessionId, ctx.channel());
        Channel creatorChannel = ConnectionRegistry.getUserChannel(pending.creatorId);
        if (creatorChannel != null) {
            ConnectionRegistry.joinSession(sessionId, creatorChannel);
        }

        // 通知双方
        ObjectNode joinedMsg = mapper.createObjectNode();
        joinedMsg.put("type", "PLAYER_JOINED");
        joinedMsg.put("session_id", sessionId.toString());
        joinedMsg.put("username", user.username);
        joinedMsg.put("message", user.username + " has joined. Both players please send READY.");
        ConnectionRegistry.broadcastToSession(sessionId, joinedMsg.toString());
    }

    /**
     * 准备就绪
     * 参数: session_id
     */
    private void handleReady(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = json.has("session_id") ? json.get("session_id").asText() : null;
        
        if (sessionIdStr == null) {
            sendError(ctx, "INVALID_PARAMS", "session_id is required");
            return;
        }

        UUID sessionId = UUID.fromString(sessionIdStr);
        PendingSession pending = PendingSession.get(sessionId);
        
        if (pending == null) {
            sendError(ctx, "SESSION_NOT_FOUND", "Session not found or already started");
            return;
        }

        // 标记准备状态
        if (user.getUserID().equals(pending.creatorId)) {
            pending.creatorReady = true;
        } else if (user.getUserID().equals(pending.targetId)) {
            pending.targetReady = true;
        } else {
            sendError(ctx, "ACCESS_DENIED", "You are not part of this session");
            return;
        }

        // 通知对方
        ObjectNode readyMsg = mapper.createObjectNode();
        readyMsg.put("type", "PLAYER_READY");
        readyMsg.put("session_id", sessionId.toString());
        readyMsg.put("username", user.username);
        ConnectionRegistry.broadcastToSession(sessionId, readyMsg.toString());

        // 检查是否双方都准备好了
        if (pending.bothReady()) {
            startSession(pending);
        }
    }

    /**
     * 正式开始对局
     */
    private void startSession(PendingSession pending) throws Exception {
        // 创建正式的 Session
        Session session = new Session(
            pending.getRedPlayerId(),
            pending.getBlackPlayerId(),
            pending.initialLayout,
            pending.isTimed,
            pending.durationPerSide
        );

        // 注册到 SessionManager
        GameSessionManager.registerSession(session);

        // 记录初始化动作
        ActionRepository.save(pending.sessionId, 
            new DoInitialization(pending.creatorId, pending.initialLayout), 1);

        // 移除 PendingSession
        PendingSession.remove(pending.sessionId);

        // 通知双方游戏开始
        ObjectNode startMsg = mapper.createObjectNode();
        startMsg.put("type", "GAME_START");
        startMsg.put("session_id", session.getSessionID().toString());
        startMsg.put("red_player_id", pending.getRedPlayerId().toString());
        startMsg.put("black_player_id", pending.getBlackPlayerId().toString());
        startMsg.put("is_timed", pending.isTimed);
        startMsg.put("duration", pending.durationPerSide);
        startMsg.put("fen_code", pending.initialLayout.toString());
        startMsg.put("current_side", "RED");
        startMsg.put("message", "Game started! Red moves first.");
        
        ConnectionRegistry.broadcastToSession(pending.sessionId, startMsg.toString());
    }

    /**
     * 取消对局
     */
    private void handleCancelSession(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = json.has("session_id") ? json.get("session_id").asText() : null;
        
        if (sessionIdStr == null) {
            sendError(ctx, "INVALID_PARAMS", "session_id is required");
            return;
        }

        UUID sessionId = UUID.fromString(sessionIdStr);
        PendingSession pending = PendingSession.get(sessionId);
        
        if (pending == null) {
            sendError(ctx, "SESSION_NOT_FOUND", "Session not found");
            return;
        }

        // 只有创建者可以取消
        if (!user.getUserID().equals(pending.creatorId) && !user.getUserID().equals(pending.targetId)) {
            sendError(ctx, "ACCESS_DENIED", "Only the creator and target can cancel the session");
            return;
        }

        // 通知双方
        ObjectNode cancelMsg = mapper.createObjectNode();
        cancelMsg.put("type", "SESSION_CANCELLED");
        cancelMsg.put("session_id", sessionId.toString());
        cancelMsg.put("message", "Session cancelled by " + user.username);
        ConnectionRegistry.broadcastToSession(sessionId, cancelMsg.toString());

        // 清理
        PendingSession.remove(sessionId);
    }

    // ==================== Phase 2: Gameplay ====================

    /**
     * 验证 Session 权限
     */
    private Session validateSessionAccess(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = json.has("session_id") ? json.get("session_id").asText() : null;
        
        if (sessionIdStr == null) {
            sendError(ctx, "INVALID_PARAMS", "session_id is required");
            return null;
        }

        UUID sessionId = UUID.fromString(sessionIdStr);
        Session session = GameSessionManager.getSession(sessionId);
        
        if (session == null) {
            sendError(ctx, "SESSION_NOT_FOUND", "Session not found");
            return null;
        }

        // 检查是否是参与者
        if (!session.isPlayerInSession(user.getUserID())) {
            sendError(ctx, "ACCESS_DENIED", "You are not a participant of this session");
            return null;
        }

        return session;
    }

    /**
     * 走棋
     * 参数: session_id, from_x, from_y, to_x, to_y
     */
    private void handleMove(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        // 检查是否轮到该玩家
        if (!user.getUserID().equals(session.getCurrentPlayerID())) {
            sendError(ctx, "NOT_YOUR_TURN", "It's not your turn");
            return;
        }

        int fromX = json.get("from_x").asInt();
        int fromY = json.get("from_y").asInt();
        int toX = json.get("to_x").asInt();
        int toY = json.get("to_y").asInt();

        // 获取棋子
        PieceOnBoard piece = session.getBoard().at(fromX, fromY);
        if (piece == null) {
            sendError(ctx, "INVALID_MOVE", "No piece at source position");
            return;
        }

        // 检查是否是自己的棋子
        Side currentSide = session.getCurrentSide();
        if (piece.getSide() != currentSide) {
            sendError(ctx, "INVALID_MOVE", "Not your piece");
            return;
        }

        // 检查目标位置是否合法
        Location to = new Location(toX, toY);
        if (!piece.legalDests().contains(to)) {
            sendError(ctx, "INVALID_MOVE", "Illegal move");
            return;
        }

        // 执行移动
        MoveOnBoard mob = new MoveOnBoard(piece, to);
        MoveOnBoardNotated notated = session.move(mob);

        // 更新计时（如果需要）
        // TODO: 实现计时逻辑

        // 记录到数据库
        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), 
            new DoMove(user.getUserID(), notated), actionNum);

        // 广播走棋结果
        ObjectNode moveMsg = mapper.createObjectNode();
        moveMsg.put("type", "MOVE");
        moveMsg.put("session_id", session.getSessionID().toString());
        moveMsg.put("player_id", user.getUserID().toString());
        moveMsg.put("from_x", fromX);
        moveMsg.put("from_y", fromY);
        moveMsg.put("to_x", toX);
        moveMsg.put("to_y", toY);
        moveMsg.put("notation_chn", notated.getNotationChn());
        moveMsg.put("notation_eng", notated.getNotationEng());
        moveMsg.put("fen_code", new FENCode(session).toString());
        moveMsg.put("current_side", session.getCurrentSide().name());
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), moveMsg.toString());

        // 检查胜负
        // TODO: 实现将军/将死检测
    }

    /**
     * 悔棋
     * 参数: session_id
     */
    private void handleUndo(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        // 计时对局禁止悔棋
        if (session.isTimed()) {
            sendError(ctx, "UNDO_DISABLED", "Undo is disabled in timed games");
            return;
        }

        // 执行悔棋
        boolean success = session.undo(user.getUserID());
        if (!success) {
            sendError(ctx, "UNDO_FAILED", "Cannot undo: no moves to undo or not your turn");
            return;
        }

        // 记录到数据库
        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoUndo(user.getUserID()), actionNum);

        // 广播悔棋结果
        ObjectNode undoMsg = mapper.createObjectNode();
        undoMsg.put("type", "UNDO");
        undoMsg.put("session_id", session.getSessionID().toString());
        undoMsg.put("player_id", user.getUserID().toString());
        undoMsg.put("fen_code", new FENCode(session).toString());
        undoMsg.put("current_side", session.getCurrentSide().name());
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), undoMsg.toString());
    }

    /**
     * 请求和棋
     * 参数: session_id
     */
    private void handleDrawRequest(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        // 记录到数据库
        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoDrawRequest(user.getUserID()), actionNum);

        // 通知对方
        ObjectNode drawReqMsg = mapper.createObjectNode();
        drawReqMsg.put("type", "DRAW_REQUEST");
        drawReqMsg.put("session_id", session.getSessionID().toString());
        drawReqMsg.put("player_id", user.getUserID().toString());
        drawReqMsg.put("message", "Opponent requests a draw. Reply with DRAW_REPLY.");
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), drawReqMsg.toString());
    }

    /**
     * 回应和棋
     * 参数: session_id, accepted (true/false)
     */
    private void handleDrawReply(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        boolean accepted = json.has("accepted") && json.get("accepted").asBoolean();

        // 记录到数据库
        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoDrawReply(user.getUserID(), accepted), actionNum);

        // 广播结果
        ObjectNode drawReplyMsg = mapper.createObjectNode();
        drawReplyMsg.put("type", "DRAW_REPLY");
        drawReplyMsg.put("session_id", session.getSessionID().toString());
        drawReplyMsg.put("player_id", user.getUserID().toString());
        drawReplyMsg.put("accepted", accepted);
        
        if (accepted) {
            drawReplyMsg.put("result", "DRAW");
            drawReplyMsg.put("message", "Game ended in a draw by agreement.");
            // TODO: 更新 Session 状态为结束
        } else {
            drawReplyMsg.put("message", "Draw request declined. Game continues.");
        }
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), drawReplyMsg.toString());
    }

    /**
     * 认输
     * 参数: session_id
     */
    private void handleResign(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        // 确定胜者
        UUID winnerId = user.getUserID().equals(session.getRedPlayerID()) 
            ? session.getBlackPlayerID() 
            : session.getRedPlayerID();

        // 记录到数据库
        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoResign(user.getUserID()), actionNum);

        // 广播结果
        ObjectNode resignMsg = mapper.createObjectNode();
        resignMsg.put("type", "RESIGN");
        resignMsg.put("session_id", session.getSessionID().toString());
        resignMsg.put("player_id", user.getUserID().toString());
        resignMsg.put("winner_id", winnerId.toString());
        resignMsg.put("result", user.getUserID().equals(session.getRedPlayerID()) ? "BLACK_WIN" : "RED_WIN");
        resignMsg.put("message", "Game ended. " + user.username + " resigned.");
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), resignMsg.toString());

        // TODO: 更新 Session 状态为结束
    }

    /**
     * 获取当前游戏状态
     * 参数: session_id
     */
    private void handleGetState(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        ObjectNode stateMsg = mapper.createObjectNode();
        stateMsg.put("type", "GAME_STATE");
        stateMsg.put("session_id", session.getSessionID().toString());
        stateMsg.put("fen_code", new FENCode(session).toString());
        stateMsg.put("current_side", session.getCurrentSide().name());
        stateMsg.put("current_player_id", session.getCurrentPlayerID().toString());
        stateMsg.put("red_player_id", session.getRedPlayerID().toString());
        stateMsg.put("black_player_id", session.getBlackPlayerID().toString());
        stateMsg.put("is_timed", session.isTimed());
        stateMsg.put("move_count", session.getBoardHistory().size() - 1);
        
        sendJson(ctx, stateMsg);
    }

    // ==================== Utility Methods ====================

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
        if (evt instanceof IdleStateEvent) {
            IdleStateEvent e = (IdleStateEvent) evt;
            if (e.state() == IdleState.READER_IDLE) {
                // 60秒无读取，发送心跳检测
                sendResponse(ctx, "PING", null);
            } else if (e.state() == IdleState.WRITER_IDLE) {
                // 30秒无写入，发送心跳
                sendResponse(ctx, "HEARTBEAT", null);
            }
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        cause.printStackTrace();
        sendError(ctx, "SERVER_ERROR", cause.getMessage());
        ctx.close();
    }

    private void sendResponse(ChannelHandlerContext ctx, String type, String message) {
        ObjectNode response = mapper.createObjectNode();
        response.put("type", type);
        if (message != null) {
            response.put("message", message);
        }
        response.put("timestamp", System.currentTimeMillis());
        ctx.writeAndFlush(response.toString() + "\n");
    }

    private void sendError(ChannelHandlerContext ctx, String code, String message) {
        ObjectNode response = mapper.createObjectNode();
        response.put("type", "ERROR");
        response.put("code", code);
        response.put("message", message);
        response.put("timestamp", System.currentTimeMillis());
        ctx.writeAndFlush(response.toString() + "\n");
    }

    private void sendJson(ChannelHandlerContext ctx, ObjectNode json) {
        json.put("timestamp", System.currentTimeMillis());
        ctx.writeAndFlush(json.toString() + "\n");
    }
}
