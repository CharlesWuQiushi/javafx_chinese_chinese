package session;

import core.MoveOnBoardNotated;
import java.util.UUID;

public final class DoMove extends Action {
	protected MoveOnBoardNotated move;
	public DoMove (UUID playerID, MoveOnBoardNotated move) {
		super (playerID);
		this.move = move;
	}

	public MoveOnBoardNotated getMove() {
		return move;
	}
}
