package client;

/**
 * 服务器配置
 * 切换 USE_LOCAL 来决定连接本地还是远程服务器
 */
public class ServerConfig {
    // 开发环境切换：true=本地测试, false=连接真实服务器
    public static final boolean USE_LOCAL = true;  // 开发时设为 true，上线改为 false
    
    // 本地服务器
    private static final String LOCAL_HOST = "localhost";
    private static final int LOCAL_HTTPS_PORT = 8443;
    private static final int LOCAL_TCP_PORT = 9000;
    
    // 真实服务器（后端提供的 IPv6 地址）
    private static final String REMOTE_HOST = "[2001:da8:201d:1108::fc5e]";
    private static final int REMOTE_HTTPS_PORT = 8443;  // 需要跟后端确认
    private static final int REMOTE_TCP_PORT = 9000;
    
    public static String getHost() {
        return USE_LOCAL ? LOCAL_HOST : REMOTE_HOST;
    }
    
    public static int getHttpsPort() {
        return USE_LOCAL ? LOCAL_HTTPS_PORT : REMOTE_HTTPS_PORT;
    }
    
    public static int getTcpPort() {
        return USE_LOCAL ? LOCAL_TCP_PORT : REMOTE_TCP_PORT;
    }
    
    /**
     * 获取完整的服务器信息（用于调试）
     */
    public static String getServerInfo() {
        return String.format("Server: %s, HTTPS: %d, TCP: %d, Mode: %s",
            getHost(), getHttpsPort(), getTcpPort(), USE_LOCAL ? "LOCAL" : "REMOTE");
    }

    // 开关：完全放弃安全连接，使用明文 HTTP/TCP（仅用于开发/测试）
    // WARNING: 启用后会关闭所有 TLS/主机名验证，网络连接不再安全
    public static final boolean USE_PLAINTEXT = true;
}