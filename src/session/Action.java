package session;

import java.util.UUID;

public abstract class Action {
	UUID playerID;
	Action (UUID playerID) {
		this.playerID = playerID;
	}
}
