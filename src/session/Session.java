package session;

import user.User;
import core.*;
import java.util.ArrayList;

public class Session {
	protected ArrayList<Board> history;
	protected User[] users;
	protected Status status;

	public Board getCurrentBoard () {
		return history.get (history.size() - 1);
	}
	public Side getTurn () {
		return history.size() % 2 == 0 ? Side.RED : Side.BLACK;
	}
	public Object move (Piece piece, Location dest) {
		Board board = getCurrentBoard();
		Object result = board.move (piece, dest);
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
