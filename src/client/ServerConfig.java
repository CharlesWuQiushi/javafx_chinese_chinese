package client;

public class ServerConfig {
    public static final boolean USE_LOCAL = false;
    
    private static final String LOCAL_HOST = "localhost";
    private static final int LOCAL_HTTPS_PORT = 8443;
    private static final int LOCAL_TCP_PORT = 9000;
    
    private static final String REMOTE_HOST = "2001:da8:201d:1108::fc5e";
    private static final int REMOTE_HTTPS_PORT = 8443;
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
}