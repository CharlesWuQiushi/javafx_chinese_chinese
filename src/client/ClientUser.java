package client;

import java.util.UUID;

/**
 * 客户端用户信息
 * 使用 record 实现不可变数据类
 */
public record ClientUser(
    UUID userID,
    String username,
    String token
) {
    /**
     * 获取用户 ID（别名方法，兼容 id() 调用）
     */
    public UUID id() {
        return userID;
    }
    
    /**
     * 检查是否有有效的 token
     */
    public boolean hasToken() {
        return token != null && !token.isBlank();
    }

    @Override
    public String toString() {
        return "ClientUser{userID=%s, username='%s', hasToken=%s}"
            .formatted(userID, username, hasToken());
    }
}
