package session;

import core.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;

import static server.JsonHelpers.*;

public class Session {
	protected UUID sessionID;
	protected UUID redPlayerID, blackPlayerID;

	protected ArrayList<FENCode> boardHistory;
	protected ArrayList<MoveOnBoardNotated> movesHistory;
	protected Board board;

	protected boolean isTimed;
	protected int durationPerSide;
	protected int durationPerMove;

	protected UUID drawRequestById;

	public Session(UUID redPlayerID, UUID blackPlayerID, FENCode initial_layout,
			boolean isTimed, int durationPerSide, int durationPerMove) {

		this.board = new Board(initial_layout);

		this.sessionID = UUID.randomUUID();
		this.redPlayerID = redPlayerID;
		this.blackPlayerID = blackPlayerID;

		this.movesHistory = new ArrayList<>();
		this.boardHistory = new ArrayList<>();
		this.boardHistory.add(initial_layout);

		this.isTimed = isTimed;
		this.durationPerSide = durationPerSide;
		this.durationPerMove = durationPerMove;

		this.drawRequestById = null;
	}

	public Session() {
	}

	/* Getters */

	public boolean isTimed() {
		return isTimed;
	}

	public UUID getSessionID() {
		return sessionID;
	}

	public UUID getRedPlayerID() {
		return redPlayerID;
	}

	public UUID getBlackPlayerID() {
		return blackPlayerID;
	}

	public void setRedPlayerID(UUID redPlayer) {
		this.redPlayerID = redPlayer;
	}

	public void setBlackPlayerID(UUID blackPlayer) {
		this.blackPlayerID = blackPlayer;
	}

	public List<FENCode> getBoardHistory() {
		return List.copyOf(boardHistory);
	}

	public int getBoardHistorySize() {
		return boardHistory.size();
	}

	public Board getBoard() {
		return board;
	}

	public Side getCurrentSide() {
		return boardHistory.size() % 2 == 1 ? Side.RED : Side.BLACK;
	}

	public UUID getCurrentPlayerID() {
		return getCurrentSide() == Side.RED ? redPlayerID : blackPlayerID;
	}

	public UUID getOpponentPlayerID(UUID playerID) {
		if (!isPlayerInSession(playerID))
			return null;
		return playerID.equals(redPlayerID) ? blackPlayerID : redPlayerID;
	}

	public List<MoveOnBoardNotated> getMovesHistory() {
		return List.copyOf(movesHistory);
	}

	/* Operations */

	public MoveOnBoardNotated move(int fx, int fy, int tx, int ty) {
		PieceOnBoard piece = board.at(fx, fy);
		if (piece == null)
			return null;
		Side currentSide = getCurrentSide();
		if (piece.getSide() != currentSide)
			return null;
		Location to = new Location(tx, ty);
		if (!piece.legalDests().contains(to))
			return null;

		MoveOnBoard mob = new MoveOnBoard(piece, to);
		return move(mob);
	}

	public MoveOnBoardNotated move(MoveOnBoard m) {
		synchronized (this) {
			MoveOnBoardNotated mot = board.move(m);
			boardHistory.add(new FENCode(board));
			movesHistory.add(mot);
			return mot;
		}
	}

	public boolean isPlayerInSession(UUID playerID) {
		return playerID.equals(redPlayerID) || playerID.equals(blackPlayerID);
	}

	public boolean undo(UUID playerID) {
		synchronized (this) {
			Side sideToMove = getCurrentSide();
			if (!isPlayerInSession(playerID))
				return false;
			int delta = 2;
			if ((sideToMove == Side.RED && !playerID.equals(redPlayerID)) ||
					(sideToMove == Side.BLACK && !playerID.equals(blackPlayerID)))
				delta = 1;
			if (boardHistory.size() <= delta)
				return false;
			FENCode fen = boardHistory.get(boardHistory.size() - delta);
			fen.decodeToBoard(board);
			while (delta > 0) {
				boardHistory.removeLast();
				movesHistory.removeLast();
				delta--;
			}
			return true;
		}
	}

	public void requestDraw(UUID playerId) {
		synchronized (this) {
			if (isPlayerInSession(playerId)) {
				drawRequestById = playerId;
			}
		}
	}

	public UUID getDrawRequestorId() {
		return drawRequestById;
	}

	/* Utils */

	public ObjectNode toJsonNode(boolean detailed) {
		ObjectNode node = mapper.createObjectNode();
		synchronized (this) {
			node.put("session_id", sessionID.toString());
			node.put("red_player_id", redPlayerID.toString());
			node.put("black_player_id", blackPlayerID.toString());
			node.put("is_timed", isTimed);
			node.put("duration_per_side", durationPerSide);
			node.put("duration_per_move", durationPerMove);
			node.put("current_side", getCurrentSide().name());
			node.put("current_player_id", getCurrentPlayerID().toString());
			node.put("fen_code", board.getFENCode().toString());
			node.put("move_count", movesHistory.size());
			if (!detailed) {
				return node;
			}

			var boardHistoryArray = mapper.createArrayNode();
			for (FENCode fen : boardHistory) {
				boardHistoryArray.add(fen.toString());
			}
			node.set("board_history", boardHistoryArray);

			var movesHistoryArray = mapper.createArrayNode();
			for (MoveOnBoardNotated move : movesHistory) {
				movesHistoryArray.add(move.toJsonNode());
			}
			node.set("moves_history", movesHistoryArray);
			return node;
		}
	}

	public String toJsonString(boolean detailed) {
		return toJsonNode(detailed).toString();
	}
}
