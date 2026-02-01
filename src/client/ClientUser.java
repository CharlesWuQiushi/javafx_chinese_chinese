package client;

import java.util.UUID;

public record ClientUser(
    UUID userID,
    String username,
    String token
) {
    public UUID id() {
        return userID;
    }
    public boolean hasToken() {
        return token != null && !token.isBlank();
    }
    @Override
    public String toString() {
        return "ClientUser{userID=%s, username='%s', hasToken=%s}"
            .formatted(userID, username, hasToken());
    }
}
