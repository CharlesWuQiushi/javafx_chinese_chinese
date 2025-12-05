package session;

import java.util.UUID;

public abstract class Action {
	protected UUID playerID;
	Action (UUID playerID) {
		this.playerID = playerID;
	}

	public UUID getPlayerID() {
		return playerID;
	}
}
