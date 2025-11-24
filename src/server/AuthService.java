package server;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import user.User;
import java.util.UUID;

/**
 * 简单的认证服务：注册、登录、token 管理（内存）。
 * 注意：生产环境请使用持久化存储、HTTPS/TLS、过期/刷新机制等。
 */
public class AuthService {
    private static final Map<String, User> usersByName = new ConcurrentHashMap<>();
    private static final Map<String, UUID> tokenToUuid = new ConcurrentHashMap<>();

    public static boolean register(String username, String nickname, String password) {
        if (usersByName.containsKey(username)) return false;
        User u = new User(username, nickname, password);
        usersByName.put(username, u);
        return true;
    }

    public static String login(String username, String password) {
        User u = usersByName.get(username);
        if (u == null) return null;
        Object v = u.verify(password);
        if (v instanceof String) {
            String token = (String) v;
            tokenToUuid.put(token, u.uuid);
            return token;
        }
        return null;
    }

    public static UUID uuidOfToken(String token) {
        return tokenToUuid.get(token);
    }

    public static User findByUsername(String username) {
        return usersByName.get(username);
    }
}
