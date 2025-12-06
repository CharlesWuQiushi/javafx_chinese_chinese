package server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import core.*;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import session.*;

import java.util.List;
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

            if (token == null || token.isBlank()) {
                sendError(ctx, "TOKEN_REQUIRED", "Token is required for all commands");
                return;
            }

            User user = UserRepository.findByToken(token);
            if (user == null) {
                sendError(ctx, "INVALID_TOKEN", "Invalid or expired token");
                return;
            }

            // 检查是否是新连接（首次认证）
            boolean isNewConnection = ConnectionRegistry.getChannelUser(ctx.channel()) == null;
            ConnectionRegistry.registerUser(user.getUserID(), ctx.channel());

            // 新连接时发送恢复状态（pending sessions 和 ongoing session）
            if (isNewConnection)
                sendReconnectState(ctx, user);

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
        User targetUser = UserRepository.findByUsername(targetUsername);
        if (targetUser == null) {
            sendError(ctx, "USER_NOT_FOUND", "Target user not found: " + targetUsername);
            return;
        }

        if (targetUser.getUserID().equals(user.getUserID())) {
            sendError(ctx, "INVALID_TARGET", "Cannot create session with yourself");
            return;
        }

        FENCode fenCode = null;
        if (fenCodeStr != null && !fenCodeStr.isBlank()) {
            try {
                fenCode = new FENCode(fenCodeStr);
            } catch (IllegalArgumentException e) {
                sendError(ctx, "INVALID_FEN", "Invalid FEN code: " + e.getMessage());
                return;
            }
        } else {
            fenCode = FENCode.INITIAL_CODE;
        }

        PendingSession pending = PendingSession.create(
            user.getUserID(), user.username, targetUsername,
            isRed, fenCode, isTimed, duration
        );

        // 通知创建者
        ObjectNode response = mapper.createObjectNode();
        response.put("type", "SESSION_CREATED");
        response.put("session_id", pending.sessionId.toString());
        response.put("target_username", targetUsername);
        response.put("fen_code", fenCode.toString());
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
            invite.put("fen_code", fenCode.toString());
            ConnectionRegistry.sendToUser(targetUser.getUserID(), invite.toString());
        }
    }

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

        if (!pending.targetUsername.equals(user.username)) {
            sendError(ctx, "ACCESS_DENIED", "You are not invited to this session");
            return;
        }

        pending.targetId = user.getUserID();

        // 自动取消该用户收到的其他所有邀请
        List<PendingSession> cancelled = PendingSession.cancelAllInvitesTo(user.username, sessionId);
        for (PendingSession cp : cancelled) {
            // 通知被取消邀请的创建者
            ObjectNode cancelMsg = mapper.createObjectNode();
            cancelMsg.put("type", "SESSION_AUTO_CANCELLED");
            cancelMsg.put("session_id", cp.sessionId.toString());
            cancelMsg.put("reason", user.username + " accepted another invitation");
            ConnectionRegistry.sendToUser(cp.creatorId, cancelMsg.toString());
        }

        ConnectionRegistry.joinSession(sessionId, ctx.channel());
        Channel creatorChannel = ConnectionRegistry.getUserChannel(pending.creatorId);
        if (creatorChannel != null) {
            ConnectionRegistry.joinSession(sessionId, creatorChannel);
        }
    
        ObjectNode joinedMsg = mapper.createObjectNode();
        joinedMsg.put("type", "PLAYER_JOINED");
        joinedMsg.put("session_id", sessionId.toString());
        joinedMsg.put("username", user.username);
        joinedMsg.put("message", user.username + " has joined. Both players please send READY.");
        ConnectionRegistry.broadcastToSession(sessionId, joinedMsg.toString());
    }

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

    private void startSession(PendingSession pending) throws Exception {
        Session session = new Session(
            pending.getRedPlayerId(),
            pending.getBlackPlayerId(),
            pending.initialLayout,
            pending.isTimed,
            pending.durationPerSide
        );

        GameSessionManager.registerSession(session);

        ActionRepository.save(pending.sessionId, 
            new DoInitialization(pending.creatorId, pending.initialLayout), 1);

        PendingSession.remove(pending.sessionId);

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


        if (!user.getUserID().equals(pending.creatorId) && !user.getUserID().equals(pending.targetId)) {
            sendError(ctx, "ACCESS_DENIED", "Only the creator and target can cancel the session");
            return;
        }

        ObjectNode cancelMsg = mapper.createObjectNode();
        cancelMsg.put("type", "SESSION_CANCELLED");
        cancelMsg.put("session_id", sessionId.toString());
        cancelMsg.put("message", "Session cancelled by " + user.username);
        ConnectionRegistry.broadcastToSession(sessionId, cancelMsg.toString());

        PendingSession.remove(sessionId);
    }

    // ==================== Phase 2: Gameplay ====================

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

        if (!session.isPlayerInSession(user.getUserID())) {
            sendError(ctx, "ACCESS_DENIED", "You are not a participant of this session");
            return null;
        }

        return session;
    }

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
        
        // 检查是否送将
        Verdict verdict = mob.getVerdict();
        if (verdict == Verdict.SUICIDE) {
            sendError(ctx, "INVALID_MOVE", "Suicide move (exposes your general)");
            return;
        }
        
        MoveOnBoardNotated notated = session.move(mob);

        // TODO: 实现计时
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
        moveMsg.put("verdict", verdict.name());
        
        // 检查是否将军
        if (verdict == Verdict.CHECK) {
            moveMsg.put("is_check", true);
            moveMsg.put("message", "Check!");
        }
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), moveMsg.toString());

        // 检查胜负：CHECKMATE 或 STALEMATE 结束对局
        if (verdict == Verdict.CHECKMATE || verdict == Verdict.STALEMATE) {
            UUID winnerId = user.getUserID(); // 走棋方获胜
            String result = user.getUserID().equals(session.getRedPlayerID()) ? "RED_WIN" : "BLACK_WIN";
            
            // 广播对局结束
            ObjectNode endMsg = mapper.createObjectNode();
            endMsg.put("type", "GAME_END");
            endMsg.put("session_id", session.getSessionID().toString());
            endMsg.put("winner_id", winnerId.toString());
            endMsg.put("result", result);
            endMsg.put("verdict", verdict.name());
            endMsg.put("message", verdict == Verdict.CHECKMATE 
                ? "Checkmate! " + (result.equals("RED_WIN") ? "Red" : "Black") + " wins."
                : "Stalemate! " + (result.equals("RED_WIN") ? "Red" : "Black") + " wins.");
            
            ConnectionRegistry.broadcastToSession(session.getSessionID(), endMsg.toString());
            
            // 存档对局到数据库
            endSession(session, result, verdict);
        }
    }
    
    /**
     * 结束对局并存档
     */
    private void endSession(Session session, String result, Verdict verdict) throws Exception {
        UUID sessionId = session.getSessionID();
        
        // 更新数据库中的 session 状态
        SessionRepository.updateSessionStatus(sessionId, result, 
            new FENCode(session).toString(), session.getCurrentSide().name());
        
        // 从活跃 session 中移除
        GameSessionManager.removeSession(sessionId);
        
        // 清理 channel group
        ConnectionRegistry.clearSession(sessionId);
    }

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

        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoUndo(user.getUserID()), actionNum);

        ObjectNode undoMsg = mapper.createObjectNode();
        undoMsg.put("type", "UNDO");
        undoMsg.put("session_id", session.getSessionID().toString());
        undoMsg.put("player_id", user.getUserID().toString());
        undoMsg.put("fen_code", new FENCode(session).toString());
        undoMsg.put("current_side", session.getCurrentSide().name());

        ConnectionRegistry.broadcastToSession(session.getSessionID(), undoMsg.toString());
    }

    private void handleDrawRequest(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoDrawRequest(user.getUserID()), actionNum);

        ObjectNode drawReqMsg = mapper.createObjectNode();
        drawReqMsg.put("type", "DRAW_REQUEST");
        drawReqMsg.put("session_id", session.getSessionID().toString());
        drawReqMsg.put("player_id", user.getUserID().toString());
        drawReqMsg.put("message", "Opponent requests a draw. Reply with DRAW_REPLY.");
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), drawReqMsg.toString());
    }

    private void handleDrawReply(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        boolean accepted = json.has("accepted") && json.get("accepted").asBoolean();

        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoDrawReply(user.getUserID(), accepted), actionNum);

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

    private void handleResign(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null) return;

        UUID winnerId = user.getUserID().equals(session.getRedPlayerID()) 
            ? session.getBlackPlayerID() 
            : session.getRedPlayerID();

        int actionNum = ActionRepository.getNextActionNumber(session.getSessionID());
        ActionRepository.save(session.getSessionID(), new DoResign(user.getUserID()), actionNum);

        ObjectNode resignMsg = mapper.createObjectNode();
        resignMsg.put("type", "RESIGN");
        resignMsg.put("session_id", session.getSessionID().toString());
        resignMsg.put("player_id", user.getUserID().toString());
        resignMsg.put("winner_id", winnerId.toString());
        resignMsg.put("result", user.getUserID().equals(session.getRedPlayerID()) ? "BLACK_WIN" : "RED_WIN");
        resignMsg.put("message", "Game ended. " + user.username + " resigned.");
        
        ConnectionRegistry.broadcastToSession(session.getSessionID(), resignMsg.toString());
    }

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

    // ==================== Utility ====================

    /**
     * 用户重连时发送恢复状态
     * 包括：pending sessions（发出和收到的邀请）和 ongoing session（进行中的对局）
     */
    private void sendReconnectState(ChannelHandlerContext ctx, User user) {
        ObjectNode stateMsg = mapper.createObjectNode();
        stateMsg.put("type", "RECONNECT_STATE");
        
        // 1. 检查进行中的对局
        Session ongoingSession = GameSessionManager.getSessionByUser(user.getUserID());
        if (ongoingSession != null) {
            // 重新加入 session 的 channel group
            ConnectionRegistry.joinSession(ongoingSession.getSessionID(), ctx.channel());
            
            ObjectNode sessionNode = mapper.createObjectNode();
            sessionNode.put("session_id", ongoingSession.getSessionID().toString());
            sessionNode.put("fen_code", new FENCode(ongoingSession).toString());
            sessionNode.put("current_side", ongoingSession.getCurrentSide().name());
            sessionNode.put("current_player_id", ongoingSession.getCurrentPlayerID().toString());
            sessionNode.put("red_player_id", ongoingSession.getRedPlayerID().toString());
            sessionNode.put("black_player_id", ongoingSession.getBlackPlayerID().toString());
            sessionNode.put("is_timed", ongoingSession.isTimed());
            sessionNode.put("move_count", ongoingSession.getBoardHistory().size() - 1);
            
            // 添加走棋历史
            ArrayNode movesArray = mapper.createArrayNode();
            for (MoveOnBoardNotated m : ongoingSession.getMovesHistory()) {
                ObjectNode moveNode = mapper.createObjectNode();
                moveNode.put("from_x", m.from.getX());
                moveNode.put("from_y", m.from.getY());
                moveNode.put("to_x", m.to.getX());
                moveNode.put("to_y", m.to.getY());
                moveNode.put("notation_chn", m.getNotationChn());
                moveNode.put("notation_eng", m.getNotationEng());
                movesArray.add(moveNode);
            }
            sessionNode.set("moves_history", movesArray);
            
            stateMsg.set("ongoing_session", sessionNode);
        }
        
        // 2. 获取所有 pending sessions（发出和收到的邀请）
        List<PendingSession> pendingSessions = PendingSession.findAllByUser(user.getUserID(), user.username);
        if (!pendingSessions.isEmpty()) {
            ArrayNode invitesArray = mapper.createArrayNode();
            
            for (PendingSession p : pendingSessions) {
                ObjectNode inviteNode = mapper.createObjectNode();
                inviteNode.put("session_id", p.sessionId.toString());
                inviteNode.put("creator_username", p.creatorUsername);
                inviteNode.put("target_username", p.targetUsername);
                inviteNode.put("is_creator", user.getUserID().equals(p.creatorId));
                inviteNode.put("your_side", user.getUserID().equals(p.creatorId) 
                    ? (p.creatorIsRed ? "RED" : "BLACK") 
                    : (p.creatorIsRed ? "BLACK" : "RED"));
                inviteNode.put("is_timed", p.isTimed);
                inviteNode.put("duration", p.durationPerSide);
                inviteNode.put("fen_code", p.initialLayout.toString());
                inviteNode.put("creator_ready", p.creatorReady);
                inviteNode.put("target_ready", p.targetReady);
                inviteNode.put("target_joined", p.targetId != null);
                invitesArray.add(inviteNode);
            }
            
            stateMsg.set("pending_sessions", invitesArray);
        }
        
        // 只有在有状态需要恢复时才发送
        if (ongoingSession != null || !pendingSessions.isEmpty()) {
            stateMsg.put("has_ongoing_session", ongoingSession != null);
            stateMsg.put("pending_session_count", pendingSessions.size());
            sendJson(ctx, stateMsg);
        }
    }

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
