package session;

import java.util.UUID;

import core.FENCode;

public class DoInitialization extends Action {
	protected FENCode initialLayout;
	DoInitialization (FENCode initialLayout) {
		super (null);
		this.initialLayout = initialLayout;
	}
}
