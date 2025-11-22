package session;

import user.User;
import core.*;
import java.util.ArrayList;
import java.util.UUID;

public class Session {
	protected UUID sessionID;
	protected UUID redPlayer, blackPlayer;

	protected Status status;
	protected ArrayList<Board> history;

	public Board getCurrentBoard () {
		return history.isEmpty () ? null : history.get (history.size() - 1);
	}
	public Side getTurn () {
		return history.size() % 2 == 0 ? Side.RED : Side.BLACK;
	}
	public UUID getRedPlayer () {
		return redPlayer;
	}
	public UUID getBlackPlayer () {
		return blackPlayer;
	}
	public Object move (PieceOnBoard piece, Location dest) {
		Board board = getCurrentBoard().copy ();
		Object result = board.move(piece, dest);
		if (result instanceof Move)
			history.add (board);
		return result;
	}
	public boolean undo () {
		if (history.isEmpty())
			return false;
		history.remove (history.size() - 1);
		return true;
	}
}
