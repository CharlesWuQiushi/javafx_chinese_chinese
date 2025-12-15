package server;

import java.sql.*;
import java.util.UUID;

public class UserRepository {

    public static void save(User user) throws SQLException {
        String sql = """
                INSERT INTO users (user_id, username, derived_key, salt, token)
                VALUES (?, ?, ?, ?, ?)
                """;

        try (Connection conn = DatabaseManager.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, user.getUserID());
            ps.setString(2, user.username);
            ps.setBytes(3, user.derivedKey);
            ps.setBytes(4, user.salt);
            ps.setString(5, user.token);
            ps.executeUpdate();
        }
    }

    private static <T extends Object> User findByCredit(String creditName, T credit) throws SQLException {
        String sql = "SELECT * FROM users WHERE " + creditName + " = ?";
        try (Connection conn = DatabaseManager.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            if (credit instanceof UUID)
                ps.setObject(1, credit);
            else
                ps.setString(1, (String) credit);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                User user = new User();
                user.userID = (UUID) rs.getObject("user_id");
                user.username = rs.getString("username");
                user.derivedKey = rs.getBytes("derived_key");
                user.salt = rs.getBytes("salt");
                user.token = rs.getString("token");
                return user;
            }
        }
        return null;
    }

    public static User findByUsername(String username) throws SQLException {
        return username == null ? null : findByCredit("username", username);
    }

    public static User findById(UUID userId) throws SQLException {
        return userId == null ? null : findByCredit("user_id", userId);
    }

    public static User findByToken(String token) throws SQLException {
        return token == null ? null : findByCredit("token", token);
    }

    public static void updateToken(UUID userId, String token) throws SQLException {
        String sql = "UPDATE users SET token = ?, last_login = CURRENT_TIMESTAMP WHERE user_id = ?";
        try (Connection conn = DatabaseManager.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, token);
            ps.setObject(2, userId);
            ps.executeUpdate();
        }
    }

    public static void clearToken(UUID userId) throws SQLException {
        updateToken(userId, null);
    }

    public static void removeUser (UUID userId) throws SQLException {
        String sql = "DELETE FROM users WHERE user_id = ?";
        try (Connection conn = DatabaseManager.getConnection();
                PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, userId);
            ps.executeUpdate();
        }
    }
}
