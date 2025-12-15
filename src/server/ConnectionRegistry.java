package server;

import io.netty.channel.Channel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.util.concurrent.GlobalEventExecutor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ConnectionRegistry {
    
    private static final Map<UUID, Channel> userChannels = new ConcurrentHashMap<>();
    private static final Map<UUID, ChannelGroup> sessionChannels = new ConcurrentHashMap<>();
    private static final Map<Channel, UUID> channelUsers = new ConcurrentHashMap<>();
    private static final Map<Channel, UUID> channelSessions = new ConcurrentHashMap<>();

    public static void registerUser(UUID userId, Channel channel) {
        Channel oldChannel = userChannels.put(userId, channel);
        channelUsers.put(channel, userId);
        if (oldChannel != null && oldChannel != channel && oldChannel.isActive()) {
            sendMessage(oldChannel, "{\"type\": \"KICKED\", \"reason\": \"logged in from another location\"}");
            channelUsers.remove(oldChannel);
            UUID sessionId = channelSessions.remove(oldChannel);
            if (sessionId != null) {
                ChannelGroup group = sessionChannels.get(sessionId);
                if (group != null) {
                    group.remove(oldChannel);
                }
            }
            oldChannel.close();
        }
    }

    public static UUID unregisterUser(Channel channel) {
        UUID userId = channelUsers.remove(channel);
        if (userId != null) {
            userChannels.remove(userId, channel);
        }
        UUID sessionId = channelSessions.remove(channel);
        if (sessionId != null) {
            ChannelGroup group = sessionChannels.get(sessionId);
            if (group != null) {
                group.remove(channel);
            }
        }
        return userId;
    }

    public static void joinSession(UUID sessionId, Channel channel) {
        ChannelGroup group = sessionChannels.computeIfAbsent(sessionId, 
            k -> new DefaultChannelGroup(GlobalEventExecutor.INSTANCE));
        group.add(channel);
        channelSessions.put(channel, sessionId);
    }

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

    public static void broadcastToSession(UUID sessionId, String message) {
        ChannelGroup group = sessionChannels.get(sessionId);
        if (group != null) {
            group.writeAndFlush(message + "\n");
        }
    }

    public static void sendToUser(UUID userId, String message) {
        sendMessage(userChannels.get(userId), message);
    }

    public static void sendMessage(Channel channel, String message) {
        if (channel != null && channel.isActive())
            channel.writeAndFlush(message + "\n");
    }

    public static Channel getUserChannel(UUID userId) {
        return userChannels.get(userId);
    }

    public static UUID getChannelUser(Channel channel) {
        return channelUsers.get(channel);
    }

    public static UUID getChannelSession(Channel channel) {
        return channelSessions.get(channel);
    }

    public static boolean isUserOnline(UUID userId) {
        Channel channel = userChannels.get(userId);
        return channel != null && channel.isActive();
    }

    /** 清理指定 session 的 channel group */
    public static void clearSession(UUID sessionId) {
        ChannelGroup group = sessionChannels.remove(sessionId);
        if (group != null) {
            for (Channel ch : group) {
                channelSessions.remove(ch);
            }
        }
    }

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
