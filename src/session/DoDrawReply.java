package session;

import java.util.UUID;

public class DoDrawReply extends Action {
	protected boolean accepted;
	DoDrawReply (UUID playerID, boolean accepted) {
		super (playerID);
		this.accepted = accepted;
	}
}
