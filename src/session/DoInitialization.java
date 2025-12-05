package session;

import java.util.UUID;

import core.FENCode;

public class DoInitialization extends Action {
	protected FENCode initialLayout;
	public DoInitialization (UUID playerID, FENCode initialLayout) {
		super (playerID);
		this.initialLayout = initialLayout;
	}

	public FENCode getInitialLayout() {
		return initialLayout;
	}
}
