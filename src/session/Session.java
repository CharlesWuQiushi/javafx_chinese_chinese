package session;

import core.*;

import java.util.ArrayList;
import java.util.UUID;

public class Session {
	protected UUID sessionID;
	protected UUID redPlayerID, blackPlayerID;

	protected ArrayList<FENCode> boardHistory;
	protected ArrayList<MoveOnBoardNotated> movesHistory;
	protected Board board;

	protected ArrayList<Action> actionHistory;

	protected boolean isTimed;
	// protected int redTimeLeft, blackTimeLeft; // seconds

	public Session(UUID redPlayerID, UUID blackPlayerID, FENCode initial_layout, boolean isTimed, int durationPerSide) {

		this.board = new Board(initial_layout);

		this.sessionID = UUID.randomUUID();
		this.redPlayerID = redPlayerID;
		this.blackPlayerID = blackPlayerID;

		this.actionHistory = new ArrayList<>();
		this.movesHistory = new ArrayList<>();//初始化
		this.boardHistory = new ArrayList<>();
		this.boardHistory.add (initial_layout);

		this.isTimed = isTimed;

		// TODO: Timers?
		// if (isTimed) {
		// 	redTimeLeft = durationPerSide;
		// 	blackTimeLeft = durationPerSide;
		// }
	}
	public Session () {}

	public boolean isTimed() {
		return isTimed;
	}
	// public int getRedTimeLeft() {
	// 	return redTimeLeft;
	// }
	// public int getBlackTimeLeft() {
	// 	return blackTimeLeft;
	// }
	// public void setRedTimeLeft(int time) {
	// 	this.redTimeLeft = time;
	// }
	// public void setBlackTimeLeft(int time) {
	// 	this.blackTimeLeft = time;
	// }

	public UUID getSessionID () {
		return sessionID;
	}
	public UUID getRedPlayerID () {
		return redPlayerID;
	}
	public UUID getBlackPlayerID () {
		return blackPlayerID;
	}
	public void setRedPlayerID (UUID redPlayer) {
		this.redPlayerID = redPlayer;
	}
	public void setBlackPlayerID (UUID blackPlayer) {
		this.blackPlayerID = blackPlayer;
	}

	public ArrayList<FENCode> getBoardHistory () {
		return boardHistory;
	}
	public Board getBoard () {
		return board;
	}
	public Side getCurrentSide () {
		return boardHistory.size() % 2 == 1 ? Side.RED : Side.BLACK;
	}
	public UUID getCurrentPlayerID () {
		return getCurrentSide() == Side.RED ? redPlayerID : blackPlayerID;
	}

	public ArrayList<MoveOnBoardNotated> getMovesHistory() {
		return movesHistory;
	}

	public MoveOnBoardNotated move (MoveOnBoard m) {
		MoveOnBoardNotated mot = board.move (m);
		boardHistory.add (new FENCode (board));
		movesHistory.add(mot);
		return mot;
	}
	public boolean isPlayerInSession (UUID playerID) {
		return playerID.equals(redPlayerID) || playerID.equals(blackPlayerID);
	}

	public boolean undo (UUID playerID) {
		Side sideToMove = getCurrentSide();
		if (!isPlayerInSession(playerID))
			return false;
		int delta = 0;
		if ((sideToMove == Side.RED && !playerID.equals(redPlayerID)) ||
			(sideToMove == Side.BLACK && !playerID.equals(blackPlayerID)))
			delta = 1;
		else delta = 2;
		if (boardHistory.size() <= delta)
			return false;
		FENCode fen = boardHistory.get (boardHistory.size() - delta);
		fen.decodeToBoard (board);
		while (delta > 0) {
			boardHistory.removeLast();
			movesHistory.removeLast();
			delta--;
		}
		return true;
	}

	public void resign(UUID playerId) {
		if (isPlayerInSession(playerId)) {
			actionHistory.add(new DoResign(playerId));
		}
	}
}
