package session;

import core.MoveOnBoardNotated;
import java.util.UUID;

public class DoMove extends Action {
	protected MoveOnBoardNotated move;
	DoMove (UUID playerID, MoveOnBoardNotated move) {
		super (playerID);
		this.move = move;
	}
}
