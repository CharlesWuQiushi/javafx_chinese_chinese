package server;

import io.netty.channel.Channel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.util.concurrent.GlobalEventExecutor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 连接注册表
 * 管理用户连接和 Session 连接组
 */
public class ConnectionRegistry {
    
    // 用户 ID -> Channel 映射（一个用户可能有多个连接，这里保留最新的）
    private static final Map<UUID, Channel> userChannels = new ConcurrentHashMap<>();
    
    // Session ID -> ChannelGroup 映射（用于广播给同一对局的双方）
    private static final Map<UUID, ChannelGroup> sessionChannels = new ConcurrentHashMap<>();
    
    // Channel -> 用户 ID 映射（反向查找）
    private static final Map<Channel, UUID> channelUsers = new ConcurrentHashMap<>();
    
    // Channel -> 当前 Session ID 映射
    private static final Map<Channel, UUID> channelSessions = new ConcurrentHashMap<>();

    /**
     * 注册用户连接
     */
    public static void registerUser(UUID userId, Channel channel) {
        // 如果用户已有旧连接，关闭旧连接
        Channel oldChannel = userChannels.put(userId, channel);
        if (oldChannel != null && oldChannel.isActive()) {
            sendMessage(oldChannel, "{\"type\": \"KICKED\", \"reason\": \"logged in from another location\"}");
            oldChannel.close();
        }
        channelUsers.put(channel, userId);
    }

    /**
     * 注销用户连接
     */
    public static void unregisterUser(Channel channel) {
        UUID userId = channelUsers.remove(channel);
        if (userId != null) {
            userChannels.remove(userId, channel);
        }
        // 从所有 session 中移除
        UUID sessionId = channelSessions.remove(channel);
        if (sessionId != null) {
            ChannelGroup group = sessionChannels.get(sessionId);
            if (group != null) {
                group.remove(channel);
            }
        }
    }

    /**
     * 将用户加入 Session 连接组
     */
    public static void joinSession(UUID sessionId, Channel channel) {
        ChannelGroup group = sessionChannels.computeIfAbsent(sessionId, 
            k -> new DefaultChannelGroup(GlobalEventExecutor.INSTANCE));
        group.add(channel);
        channelSessions.put(channel, sessionId);
    }

    /**
     * 将用户从 Session 连接组移除
     */
    public static void leaveSession(UUID sessionId, Channel channel) {
        ChannelGroup group = sessionChannels.get(sessionId);
        if (group != null) {
            group.remove(channel);
            if (group.isEmpty()) {
                sessionChannels.remove(sessionId);
            }
        }
        channelSessions.remove(channel);
    }

    /**
     * 向 Session 中的所有玩家广播消息
     */
    public static void broadcastToSession(UUID sessionId, String message) {
        ChannelGroup group = sessionChannels.get(sessionId);
        if (group != null) {
            group.writeAndFlush(message + "\n");
        }
    }

    /**
     * 向特定用户发送消息
     */
    public static void sendToUser(UUID userId, String message) {
        Channel channel = userChannels.get(userId);
        if (channel != null && channel.isActive()) {
            channel.writeAndFlush(message + "\n");
        }
    }

    /**
     * 向 Channel 发送消息
     */
    public static void sendMessage(Channel channel, String message) {
        if (channel != null && channel.isActive()) {
            channel.writeAndFlush(message + "\n");
        }
    }

    /**
     * 获取用户的 Channel
     */
    public static Channel getUserChannel(UUID userId) {
        return userChannels.get(userId);
    }

    /**
     * 获取 Channel 对应的用户 ID
     */
    public static UUID getChannelUser(Channel channel) {
        return channelUsers.get(channel);
    }

    /**
     * 获取 Channel 当前所在的 Session ID
     */
    public static UUID getChannelSession(Channel channel) {
        return channelSessions.get(channel);
    }

    /**
     * 检查用户是否在线
     */
    public static boolean isUserOnline(UUID userId) {
        Channel channel = userChannels.get(userId);
        return channel != null && channel.isActive();
    }

    /**
     * 清理所有连接
     */
    public static void clear() {
        for (Channel channel : userChannels.values()) {
            if (channel.isActive()) {
                channel.close();
            }
        }
        userChannels.clear();
        channelUsers.clear();
        sessionChannels.clear();
        channelSessions.clear();
    }
}
