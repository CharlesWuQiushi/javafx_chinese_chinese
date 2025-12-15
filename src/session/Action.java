package session;

import java.util.UUID;

public sealed abstract class Action
		permits DoDrawReply, DoDrawRequest, DoMove, DoResign, DoUndo {
	protected UUID playerID;

	Action(UUID playerID) {
		this.playerID = playerID;
	}

	public UUID getPlayerID() {
		return playerID;
	}
}
