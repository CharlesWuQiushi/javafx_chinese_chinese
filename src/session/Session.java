package session;

import core.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.node.ObjectNode;

import static server.JsonHelpers.*;

public class Session {
	protected UUID sessionID;
	protected UUID redPlayerID, blackPlayerID;
	protected String redPlayerName, blackPlayerName;
	protected boolean isRedFirst;

	protected ArrayList<FENCode> boardHistory;
	private Map<String, Integer> boardHistoryIndexMap;
	protected ArrayList<MoveOnBoardNotated> movesHistory;
	protected Board board;

	protected boolean isTimed;
	protected int durationPerSide;
	protected int durationPerMove;

	protected UUID drawRequestById;

	public Session(UUID sessionID, UUID redPlayerID, UUID blackPlayerID,
			String redPlayerName, String blackPlayerName,
			FENCode initial_layout, boolean isRedFirst,
			boolean isTimed, int durationPerSide, int durationPerMove) {

		this.board = new Board(initial_layout);
		this.sessionID = sessionID;
		this.redPlayerName = redPlayerName;
		this.blackPlayerName = blackPlayerName;
		this.redPlayerID = redPlayerID;
		this.blackPlayerID = blackPlayerID;
		this.isRedFirst = isRedFirst;

		initial_layout.fixSide (isRedFirst ? Side.RED : Side.BLACK);
		this.movesHistory = new ArrayList<>();
		this.boardHistory = new ArrayList<>();
		this.boardHistory.add(initial_layout);
		this.boardHistoryIndexMap = new HashMap<>();
		String layoutKey = initial_layout.toStringLayoutOnly();
		this.boardHistoryIndexMap.put(layoutKey, 1);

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

	public String getRedPlayerName() {
		return redPlayerName;
	}

	public String getBlackPlayerName() {
		return blackPlayerName;
	}

	public void setRedPlayerID(UUID redPlayer) {
		this.redPlayerID = redPlayer;
	}

	public void setBlackPlayerID(UUID blackPlayer) {
		this.blackPlayerID = blackPlayer;
	}

	public boolean isRedFirst() {
		return isRedFirst;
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
		return (boardHistory.size() & 1) == (isRedFirst ? 1 : 0) ? Side.RED : Side.BLACK;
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
		synchronized (this) {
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
	}

	public MoveOnBoardNotated move(MoveOnBoard m) {
		synchronized (this) {
			MoveOnBoardNotated mot = board.move(m);
			FENCode fencode = new FENCode(board, getCurrentSide());
			boardHistory.add(fencode);
			movesHistory.add(mot);
			String layoutKey = fencode.toStringLayoutOnly();
			int sameBoardCount = boardHistoryIndexMap
				.compute(layoutKey, (k, v) -> v == null ? 1 : v + 1);
			if (sameBoardCount >= 3)
				mot.verdict = Verdict.THREEFOLD_REPETITION;
			return mot;
		}
	}

	public boolean isPlayerInSession(UUID playerID) {
		return playerID.equals(redPlayerID) || playerID.equals(blackPlayerID);
	}

	public int undo(UUID playerID) {
		synchronized (this) {
			Side sideToMove = getCurrentSide();
			if (!isPlayerInSession(playerID))
				return 0;
			int delta = 2;
			if ((sideToMove == Side.RED && !playerID.equals(redPlayerID)) ||
					(sideToMove == Side.BLACK && !playerID.equals(blackPlayerID)))
				delta = 1;
			if (boardHistory.size() <= delta)
				return 0;
			FENCode fen = boardHistory.get(boardHistory.size() - 1 - delta);
			fen.decodeToBoard(board);
			int steps = delta;
			while (delta > 0) {
				var fencode = boardHistory.removeLast();
				movesHistory.removeLast();
				String layoutKey = fencode.toStringLayoutOnly();
				boardHistoryIndexMap.compute(layoutKey, (k, v) -> v == null ? 0 : v - 1);
				delta--;
			}
			return steps;
		}
	}

	public void undoExternal(int steps, FENCode fenCode) {
		synchronized (this) {
			// 更新棋盘状态
			fenCode.decodeToBoard(board);
			// 移除历史记录
			for (int i = 0; i < steps && !movesHistory.isEmpty(); i++) {
				var fencode = boardHistory.removeLast();
				movesHistory.removeLast();
				String layoutKey = fencode.toStringLayoutOnly();
				boardHistoryIndexMap.compute(layoutKey, (k, v) -> v == null ? 0 : v - 1);
			}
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
		synchronized (this) {
			ObjectNode node = mapper.createObjectNode();
			node.put("session_id", sessionID.toString());
			node.put("red_player_id", redPlayerID.toString());
			node.put("black_player_id", blackPlayerID.toString());
			node.put("is_timed", isTimed);
			node.put("duration_per_side", durationPerSide);
			node.put("duration_per_move", durationPerMove);
			node.put("is_red_first", isRedFirst);
			node.put("current_side", getCurrentSide().name());
			node.put("current_player_id", getCurrentPlayerID().toString());
			node.put("fen_code", board.getFENCode().toString());
			node.put("move_count", movesHistory.size());
			node.put("red_player_name", redPlayerName);
			node.put("black_player_name", blackPlayerName);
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
