package session;

import core.*;

import java.util.ArrayList;
import java.util.UUID;

public class Session {
	protected UUID sessionID;
	protected UUID redPlayerID, blackPlayerID;

	protected ArrayList<FENCode> boardHistory;
	protected ArrayList<Move> moves;
	protected Board board;

	protected ArrayList<Action> actionHistory;

	protected boolean isTimed;
	protected int redTimeLeft, blackTimeLeft; // seconds

	public Session(UUID redPlayerID, UUID blackPlayerID, FENCode initial_layout, boolean isTimed, int durationPerSide) {
		this.sessionID = UUID.randomUUID();
		this.redPlayerID = redPlayerID;
		this.blackPlayerID = blackPlayerID;

		this.board = new Board();
		boardHistory = new ArrayList<>();
		boardHistory.add (initial_layout);
		initial_layout.decodeToBoard(board);

		this.actionHistory = new ArrayList<>();

		this.isTimed = isTimed;
		if (isTimed) {
			redTimeLeft = durationPerSide;
			blackTimeLeft = durationPerSide;
		}
	}

	public boolean isTimed() {
		return isTimed;
	}
	public int getRedTimeLeft() {
		return redTimeLeft;
	}
	public int getBlackTimeLeft() {
		return blackTimeLeft;
	}
	public void setRedTimeLeft(int time) {
		this.redTimeLeft = time;
	}
	public void setBlackTimeLeft(int time) {
		this.blackTimeLeft = time;
	}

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

	public MoveOnBoardNotated move (MoveOnBoard m) {
		MoveOnBoardNotated mot = board.move (m);
		boardHistory.add (new FENCode (board));
		return mot;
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
			delta--;
		}
		return true;
	}

	public boolean isPlayerInSession(UUID playerId) {
		if (playerId == null) return false;
		return playerId.equals(redPlayerID) || playerId.equals(blackPlayerID);
	}
}
