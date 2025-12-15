package session;

import java.util.UUID;

public final class DoDrawReply extends Action {
	protected boolean accepted;
	public DoDrawReply (UUID playerID, boolean accepted) {
		super (playerID);
		this.accepted = accepted;
	}

	public boolean isAccepted() {
		return accepted;
	}
}
