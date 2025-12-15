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
import static server.JsonHelpers.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.sql.SQLException;

/**
 * TCP 命令处理器
 * 处理对局创建和游戏操作
 */
public class TcpCommandHandler extends SimpleChannelInboundHandler<String> {

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        System.out.println("Client connected: " + ctx.channel().remoteAddress());
        sendResponse(ctx, "CONNECTED", "Welcome to Chinese Chess Server. Please authenticate with token.");
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        System.out.println("Client disconnected: " + ctx.channel().remoteAddress());
        UUID userId = ConnectionRegistry.unregisterUser(ctx.channel());

        // Remove guests
        if (userId == null)
            return;
        try {
            User user = UserRepository.findById(userId);
            if (user != null && user.isGuest()) {
                UserRepository.removeUser(userId);
                System.out.println("[TCP] Removed guest user: " + user.username);
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, String msg) {
        try {
            System.out.println("msg:\n" + msg);
            JsonNode json = mapper.readTree(msg.trim());
            String command = getString(json, "command", "");
            String token = getString(json, "token", null);

            User user = UserRepository.findByToken(token);
            if (user == null) {
                sendError(ctx, "UNAUTHORIZED", "Invalid or expired token");
                return;
            }

            boolean isNewConnection = ConnectionRegistry.getChannelUser(ctx.channel()) == null;
            ConnectionRegistry.registerUser(user.getUserID(), ctx.channel());
            if (isNewConnection)
                sendReconnectState(ctx, user);

            switch (command.toUpperCase()) {
                case "CREATE_PENDING" -> handleCreate(ctx, json, user);
                case "INVITE" -> handleInvite(ctx, json, user);
                case "JOIN_PENDING" -> handleJoin(ctx, json, user);
                case "DECLINE_INVITATION" -> handleDecline(ctx, json, user);
                case "READY_SET", "READY_UNSET" -> handleReady(ctx, json, user);
                case "QUIT_PENDING" -> handleQuit(ctx, json, user);
                case "ABANDON_PENDING" -> handleAbandon(ctx, json, user);

                case "MOVE" -> handleMove(ctx, json, user);
                case "UNDO" -> handleUndo(ctx, json, user);
                case "DRAW_REQUEST" -> handleDrawRequest(ctx, json, user);
                case "DRAW_REPLY" -> handleDrawReply(ctx, json, user);
                case "RESIGN" -> handleResign(ctx, json, user);

                case "PING" -> sendResponse(ctx, "PONG", null);
                case "GET_STATE" -> handleGetState(ctx, json, user);

                default -> sendError(ctx, "UNKNOWN_COMMAND", "Unknown command: " + command);
            }

        } catch (Exception e) {
            e.printStackTrace();
            sendError(ctx, "PARSE_ERROR", "Failed to parse command: " + e.getMessage());
        }
    }

    // PHASE ONE: Session invitations

    private boolean isUserInOngoingSession(UUID userId) {
        return GameSessionManager.getSessionByUser(userId) != null;
    }

    private boolean isUserInPendingSession(UUID userId) {
        return PendingSession.findByCreatorId(userId) != null
                || PendingSession.findByTargetId(userId) != null;
    }

    private boolean hasUserAcceptedInvitation(UUID userId) {
        return PendingSession.findByTargetId(userId) != null;
    }

    private void handleCreate(ChannelHandlerContext ctx, JsonNode params, User user) throws Exception {
        if (isUserInOngoingSession(user.getUserID())
                || isUserInPendingSession(user.getUserID())) {
            sendError(ctx, "CREATE_PENDING_FAILED", "You are already in an ongoing session.");
            return;
        }

        boolean isRed = getBoolean(params, "is_red", true);
        String fenCodeStr = getString(params, "fen_code", null);
        boolean isTimed = getBoolean(params, "is_timed", false);
        int duration = getInt(params, "duration", 900); // 15 min
        int durationPerMove = getInt(params, "duration_per_move", 120);
        boolean isRedFirst = getBoolean(params, "is_red_first", true); // 默认红方先手

        FENCode fenCode;
        if (fenCodeStr != null && !fenCodeStr.isBlank()) {
            try {
                fenCode = new FENCode(fenCodeStr);
            } catch (IllegalArgumentException e) {
                sendError(ctx, "INVALID_FEN_CODE", "Invalid FEN code: " + e.getMessage());
                return;
            }
        } else {
            fenCode = FENCode.INITIAL_CODE;
        }

        Side sideToMove = isRedFirst ? Side.RED : Side.BLACK;
        Board board = new Board(fenCode);
        if (!board.isValidAsInitial(sideToMove)) {
            sendError(ctx, "INVALID_FEN_CODE",
                    "The provided FEN code represents an invalid / impossible board state.");
            return;
        }

        PendingSession pending = PendingSession.create(
                user.getUserID(), user.username, isRed ? Side.RED : Side.BLACK,
                fenCode, isTimed, duration, durationPerMove, isRedFirst);
        if (pending == null) {
            sendError(ctx, "CREATE_PENDING_FAILED", "You already have an active pending session. Abandon it first.");
            return;
        }

        var response = pending.toJsonNode();
        response.put("type", "SESSION_CREATED");
        ConnectionRegistry.joinSession(pending.sessionId, ctx.channel());
        sendJson(ctx, response);
    }

    private void handleInvite(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        if (isUserInOngoingSession(user.getUserID())
                || hasUserAcceptedInvitation(user.getUserID())) {
            sendError(ctx, "INVITATION_FAILED", "You are already in an ongoing or pending session.");
            return;
        }

        String targetUsername = getString(json, "target_username", "");
        String sessionIdStr = getString(json, "session_id", "");
        User targetUser = UserRepository.findByUsername(targetUsername);
        if (targetUser == null) {
            sendError(ctx, "USER_NOT_FOUND", "Target user not found: " + targetUsername);
            return;
        }
        if (isUserInOngoingSession(targetUser.getUserID())
                || isUserInPendingSession(targetUser.getUserID())) {
            sendError(ctx, "INVITATION_FAILED", "Target user is already in an ongoing/pending session.");
            return;
        }

        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        PendingSession pending = PendingSession.invite(user.getUserID(), targetUser.getUserID(), sessionId);
        if (pending == null) {
            sendError(ctx, "INVITATION_FAILED", "Failed to send invitation.");
            return;
        }

        // 发送邀请通知
        ObjectNode inviteMsg = pending.toJsonNode()
                .put("type", "SESSION_INVITE")
                .put("message", user.username + " 邀请你进行对局");
        ConnectionRegistry.sendToUser(targetUser.getUserID(), inviteMsg.toString());

        ObjectNode inviteSentMsg = mapper.createObjectNode();
        inviteSentMsg.put("type", "INVITE_SENT");
        inviteSentMsg.put("target_username", targetUsername);

        sendJson(ctx, inviteSentMsg);
    }

    private void handleJoin(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        if (isUserInOngoingSession(user.getUserID())
                || hasUserAcceptedInvitation(user.getUserID())) {
            sendError(ctx, "JOIN_FAILED", "You are already in an ongoing or pending session.");
            return;
        }

        String sessionIdStr = getString(json, "session_id", "");
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        var cancelled = PendingSession.join(user.getUserID(), user.username, sessionId);
        if (cancelled == null) {
            sendError(ctx, "JOIN_FAILED", "Failed to join the pending session.");
            return;
        }
        for (PendingSession cp : cancelled) {
            ObjectNode cancelMsg = mapper.createObjectNode()
                    .put("type", "INVITATION_AUTO_DECLINED")
                    .put("session_id", cp.sessionId.toString())
                    .put("reason", user.username + " 已接受其他邀请");
            ConnectionRegistry.sendToUser(cp.creatorId, cancelMsg.toString());
        }

        ConnectionRegistry.joinSession(sessionId, ctx.channel());
        ObjectNode joinedMsg = mapper.createObjectNode()
                .put("type", "PLAYER_JOINED")
                .put("session_id", sessionId.toString())
                .put("username", user.username)
                .put("user_id", user.getUserID().toString())
                .put("message", user.username + " 已加入，请双方发送准备指令");
        ConnectionRegistry.broadcastToSession(sessionId, joinedMsg.toString());
    }

    private void handleQuit(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = getString(json, "session_id", "");
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        boolean success = PendingSession.quit(user.getUserID(), sessionId);
        if (!success) {
            sendError(ctx, "QUIT_FAILED", "Failed to quit the pending session.");
            return;
        }

        ObjectNode quitMsg = mapper.createObjectNode()
                .put("type", "PLAYER_QUIT")
                .put("session_id", sessionId.toString())
                .put("user_id", user.getUserID().toString())
                .put("username", user.username);
        ConnectionRegistry.broadcastToSession(sessionId, quitMsg.toString());
        ConnectionRegistry.leaveSession(sessionId, ctx.channel());
    }

    private void handleReady(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = getString(json, "session_id", "");
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        boolean isReady = getString(json, "command", "").equalsIgnoreCase("READY_SET");
        var status = PendingSession.setReady(user.getUserID(), sessionId, isReady);
        if (status == PendingSession.ReadyStatus.FAILURE) {
            sendError(ctx, "SET_READY_FAILED", "Failed to set ready status.");
            return;
        }

        ObjectNode readyMsg = mapper.createObjectNode()
                .put("type", "PLAYER_" + (isReady ? "READY_SET" : "READY_UNSET"))
                .put("session_id", sessionId.toString())
                .put("username", user.username)
                .put("user_id", user.getUserID().toString());
        ConnectionRegistry.broadcastToSession(sessionId, readyMsg.toString());

        if (status == PendingSession.ReadyStatus.BOTH_READY)
            startSession(sessionId);
    }

    private void startSession(UUID sessionId) throws Exception {
        Session session = PendingSession.start(sessionId);
        if (session == null) {
            System.err.println("Failed to start session: " + sessionId);
            return;
        }

        SessionRepository.createSession(session);
        GameSessionManager.registerSession(session);
        ObjectNode startMsg = session.toJsonNode(true)
                .put("type", "GAME_START")
                .put("message", "对局开始！" + (session.isRedFirst() ? "红方先行。" : "黑方先行。"));
        ConnectionRegistry.broadcastToSession(sessionId, startMsg.toString());
    }

    private void handleAbandon(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = getString(json, "session_id", "");
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        PendingSession abandoned = PendingSession.abandon(user.getUserID(), sessionId);
        if (abandoned == null) {
            sendError(ctx, "ABANDON_FAILED", "Failed to abandon session. You may not be the creator.");
            return;
        }

        ObjectNode cancelMsg = mapper.createObjectNode()
                .put("type", "SESSION_CANCELLED")
                .put("session_id", sessionIdStr)
                .put("cancelled_by", user.username)
                .put("message", user.username + " 已取消对局");
        ConnectionRegistry.broadcastToSession(sessionId, cancelMsg.toString());
        ConnectionRegistry.clearSession(sessionId);
        sendResponse(ctx, "SESSION_ABANDONED", "对局已取消");
    }

    private void handleDecline(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = getString(json, "session_id", "");
        UUID sessionId;
        try {
            sessionId = UUID.fromString(sessionIdStr);
        } catch (IllegalArgumentException e) {
            sendError(ctx, "INVALID_SESSION_ID", "Invalid session_id format");
            return;
        }

        PendingSession pending = PendingSession.decline(user.getUserID(), sessionId);
        if (pending == null) {
            sendError(ctx, "DECLINE_FAILED", "Failed to decline invitation");
            return;
        }

        ObjectNode declineMsg = mapper.createObjectNode()
                .put("type", "INVITATION_DECLINED")
                .put("session_id", sessionIdStr)
                .put("declined_by", user.username)
                .put("declined_by_id", user.getUserID().toString())
                .put("message", user.username + " 拒绝了邀请");
        ConnectionRegistry.sendToUser(pending.getCreatorId(), declineMsg.toString());
        sendResponse(ctx, "INVITATION_DECLINED", "已拒绝邀请");
    }

    // PHASE 2: Gameplay

    private Session validateSessionAccess(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        String sessionIdStr = getString(json, "session_id");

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
        if (session == null)
            return;
        synchronized (session) {
            UUID sessionId = session.getSessionID();

            if (!user.getUserID().equals(session.getCurrentPlayerID())) {
                sendError(ctx, "NOT_YOUR_TURN", "It's not your turn");
                return;
            }

            int fromX = getInt(json, "from_x");
            int fromY = getInt(json, "from_y");
            int toX = getInt(json, "to_x");
            int toY = getInt(json, "to_y");

            MoveOnBoardNotated mobn = session.move(fromX, fromY, toX, toY);
            if (mobn == null) {
                sendError(ctx, "INVALID_MOVE", "The move is invalid.");
                return;
            }
            Verdict verdict = mobn.verdict;
            ActionRepository.saveWithAutoNumber(sessionId,
                    new DoMove(user.getUserID(), mobn));

            // 广播走棋结果
            ObjectNode moveMsg = mapper.createObjectNode()
                    .put("type", "MOVE")
                    .put("session_id", sessionId.toString())
                    .put("player_id", user.getUserID().toString())
                    .put("fen_code", new FENCode(session).toString())
                    .put("current_side", session.getCurrentSide().name())
                    .put("move_count", session.getBoardHistorySize() - 1)
                    .setAll(mobn.toJsonNode()); // 用于客户端验证消息连续性

            // 检查是否将军
            if (verdict == Verdict.CHECK) {
                moveMsg.put("is_check", true);
                moveMsg.put("message", "将军！");
            }

            ConnectionRegistry.broadcastToSession(sessionId, moveMsg.toString());

            if (verdict.isTerminal) {
                ObjectNode endMsg = mapper.createObjectNode();
                String result;
                if (verdict != Verdict.THREEFOLD_REPETITION) {

                    UUID winnerId = verdict.isActorWinner ? user.getUserID()
                            : session.getOpponentPlayerID(user.getUserID()); // 走棋方获胜
                    result = winnerId.equals(session.getRedPlayerID()) ? "RED_WIN" : "BLACK_WIN";

                    endMsg.put("type", "GAME_END")
                            .put("session_id", sessionId.toString())
                            .put("winner_id", winnerId.toString())
                            .put("result", result)
                            .put("verdict", verdict.name());
                } else {
                    result = "DRAW";
                    endMsg.put("type", "GAME_END")
                            .put("session_id", session.getSessionID().toString())
                            .put("winner_id", (String) null)
                            .put("result", "DRAW")
                            .put("verdict", "THREEFOLD_REPETITION_DRAW");
                }
                ConnectionRegistry.broadcastToSession(sessionId, endMsg.toString());

                endSession(session, result, verdict);
            }
        }
    }

    private void endSession(Session session, String result, Verdict verdict) throws Exception {
        UUID sessionId = session.getSessionID();
        SessionRepository.updateSessionStatus(sessionId, result,
                new FENCode(session).toString(), session.getCurrentSide().name());
        GameSessionManager.removeSession(sessionId);
        ConnectionRegistry.clearSession(sessionId);
    }

    private void handleUndo(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null)
            return;

        synchronized (session) {
            if (session.isTimed()) {
                sendError(ctx, "UNDO_DISABLED", "Undo is disabled in timed games");
                return;
            }
            int undoSteps = session.undo(user.getUserID());
            if (undoSteps == 0) {
                sendError(ctx, "UNDO_FAILED", "Cannot undo: no moves to undo.");
                return;
            }

            ActionRepository.saveWithAutoNumber(session.getSessionID(), new DoUndo(user.getUserID()));

            ObjectNode undoMsg = mapper.createObjectNode()
                    .put("type", "UNDO")
                    .put("session_id", session.getSessionID().toString())
                    .put("player_id", user.getUserID().toString())
                    .put("fen_code", new FENCode(session).toString())
                    .put("current_side", session.getCurrentSide().name())
                    .put("move_count", session.getBoardHistorySize() - 1) // 悔棋后的步数
                    .put("undo_steps", undoSteps); // 悔棋了几步
            ConnectionRegistry.broadcastToSession(session.getSessionID(), undoMsg.toString());
        }
    }

    private void handleDrawRequest(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null)
            return;
        synchronized (session) {
            if (session.getDrawRequestorId() != null) {
                sendError(ctx, "DRAW_REQUEST_EXISTS", "Handle previously raised request first.");
                return;
            }

            session.requestDraw(user.getUserID());
            ActionRepository.saveWithAutoNumber(session.getSessionID(), new DoDrawRequest(user.getUserID()));

            UUID opponentId = session.getOpponentPlayerID(user.getUserID());
            ObjectNode drawReqMsg = mapper.createObjectNode()
                    .put("type", "DRAW_REQUEST")
                    .put("session_id", session.getSessionID().toString())
                    .put("player_id", user.getUserID().toString())
                    .put("message", "对手请求和棋，请回复 DRAW_REPLY。");

            // Only send to opponent, not back to requester
            ConnectionRegistry.sendToUser(opponentId, drawReqMsg.toString());

        }
    }

    private void handleDrawReply(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        boolean accepted = getBoolean(json, "accepted", true);
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null)
            return;
        synchronized (session) {
            UUID sender = session.getDrawRequestorId();
            if (sender == null || sender.equals(user.getUserID())) {
                sendError(ctx, "NO_DRAW_REQUEST_TO_REPLY",
                        "Cannot reply to draw request sent by yourself or by nobody.");
                return;
            }
            session.requestDraw(user.getUserID());
            ActionRepository.saveWithAutoNumber(session.getSessionID(), new DoDrawReply(user.getUserID(), accepted));

            ObjectNode drawReplyMsg = mapper.createObjectNode()
                    .put("type", "DRAW_REPLY")
                    .put("session_id", session.getSessionID().toString())
                    .put("player_id", user.getUserID().toString())
                    .put("accepted", accepted);

            if (accepted) {
                drawReplyMsg.put("result", "DRAW");
                drawReplyMsg.put("message", "双方同意和棋，对局结束。");
            } else {
                drawReplyMsg.put("message", "和棋请求被拒绝，对局继续。");
            }

            ConnectionRegistry.broadcastToSession(session.getSessionID(), drawReplyMsg.toString());

            // 如果和棋被接受，发送 GAME_END 事件并结束对局
            if (accepted) {
                ObjectNode endMsg = mapper.createObjectNode()
                        .put("type", "GAME_END")
                        .put("session_id", session.getSessionID().toString())
                        .put("winner_id", (String) null)
                        .put("result", "DRAW")
                        .put("verdict", "REQUESTED_DRAW");
                ConnectionRegistry.broadcastToSession(session.getSessionID(), endMsg.toString());

                endSession(session, "REQUESTED_DRAW", Verdict.ONGOING);
            }
        }
    }

    private void handleResign(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null)
            return;

        synchronized (session) {
            UUID winnerId = session.getOpponentPlayerID(user.getUserID());
            var result = session.getBlackPlayerID().equals(winnerId) ? "BLACK_WIN" : "RED_WIN";

            ActionRepository.saveWithAutoNumber(session.getSessionID(), new DoResign(user.getUserID()));

            ObjectNode resignMsg = mapper.createObjectNode()
                    .put("type", "RESIGN")
                    .put("session_id", session.getSessionID().toString())
                    .put("player_id", user.getUserID().toString())
                    .put("winner_id", winnerId.toString())
                    .put("result", result)
                    .put("message", "对局结束。" + user.username + " 认输。");
            ConnectionRegistry.broadcastToSession(session.getSessionID(), resignMsg.toString());

            // 发送 GAME_END 事件
            ObjectNode endMsg = mapper.createObjectNode()
                    .put("type", "GAME_END")
                    .put("session_id", session.getSessionID().toString())
                    .put("winner_id", winnerId.toString())
                    .put("result", result)
                    .put("verdict", "RESIGN");
            ConnectionRegistry.broadcastToSession(session.getSessionID(), endMsg.toString());

            endSession(session, result, Verdict.ONGOING);
        }
    }

    private void handleGetState(ChannelHandlerContext ctx, JsonNode json, User user) throws Exception {
        Session session = validateSessionAccess(ctx, json, user);
        if (session == null)
            return;
        synchronized (session) {
            ObjectNode stateMsg = mapper.createObjectNode();
            stateMsg.put("type", "GAME_STATE");
            stateMsg.setAll(session.toJsonNode(true));
            sendJson(ctx, stateMsg);
        }
    }

    // ==================== Utility ====================

    private void sendReconnectState(ChannelHandlerContext ctx, User user) {
        ObjectNode stateMsg = mapper.createObjectNode();
        stateMsg.put("type", "RECONNECT_STATE");

        Session ongoingSession = GameSessionManager.getSessionByUser(user.getUserID());
        if (ongoingSession != null)
            synchronized (ongoingSession) {
                ConnectionRegistry.joinSession(ongoingSession.getSessionID(), ctx.channel());
                stateMsg.set("ongoing_session", ongoingSession.toJsonNode(true));
                sendJson(ctx, stateMsg);
                return;
            }

        PendingSession pending = PendingSession.findByCreatorId(user.getUserID());
        if (pending == null)
            pending = PendingSession.findByTargetId(user.getUserID());
        if (pending != null)
            synchronized (pending) {
                ConnectionRegistry.joinSession(pending.getSessionId(), ctx.channel());
                stateMsg.set("pending_session", pending.toJsonNode());
                sendJson(ctx, stateMsg);
                return;
            }

        var invitations = PendingSession.findInvitationsByTargetId(user.getUserID());
        ArrayNode invitesArray = mapper.createArrayNode();
        for (PendingSession p : invitations)
            invitesArray.add(p.toJsonNode());
        stateMsg.set("invitations", invitesArray);
        sendJson(ctx, stateMsg);
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) {
        if (evt instanceof IdleStateEvent) {
            IdleStateEvent e = (IdleStateEvent) evt;
            if (e.state() == IdleState.READER_IDLE) {
                sendResponse(ctx, "PING", null);
            } else if (e.state() == IdleState.WRITER_IDLE) {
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
        ObjectNode response = mapper.createObjectNode()
                .put("type", "ERROR")
                .put("code", code)
                .put("message", message)
                .put("timestamp", System.currentTimeMillis());
        ctx.writeAndFlush(response.toString() + "\n");
    }

    private void sendJson(ChannelHandlerContext ctx, ObjectNode json) {
        json.put("timestamp", System.currentTimeMillis());
        ctx.writeAndFlush(json.toString() + "\n");
    }
}
