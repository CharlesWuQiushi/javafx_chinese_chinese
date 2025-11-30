package session;

import java.util.UUID;

import core.FENCode;

public class DoInitialization extends Action {
	protected FENCode initialLayout;
	DoInitialization (UUID playerID, FENCode initialLayout) {
		super (playerID);
		this.initialLayout = initialLayout;
	}
}
