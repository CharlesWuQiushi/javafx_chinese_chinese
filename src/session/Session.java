package session;

import core.*;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 对局会话
 * 
 * 线程安全设计：
 * - 使用 ReentrantLock 保护所有状态修改操作
 * - 读操作返回不可变视图或副本
 */
public class Session {
	protected UUID sessionID;
	protected UUID redPlayerID, blackPlayerID;

	protected ArrayList<FENCode> boardHistory;
	protected ArrayList<MoveOnBoardNotated> movesHistory;
	protected Board board;

	protected ArrayList<Action> actionHistory;

	protected boolean isTimed;
	
	// 线程安全：保护 session 状态的锁
	private final ReentrantLock lock = new ReentrantLock();

	public Session(UUID redPlayerID, UUID blackPlayerID, FENCode initial_layout, boolean isTimed, int durationPerSide) {

		this.board = new Board(initial_layout);

		this.sessionID = UUID.randomUUID();
		this.redPlayerID = redPlayerID;
		this.blackPlayerID = blackPlayerID;

		this.actionHistory = new ArrayList<>();
		this.movesHistory = new ArrayList<>();
		this.boardHistory = new ArrayList<>();
		this.boardHistory.add(initial_layout);

		this.isTimed = isTimed;
	}
	
	public Session() {}

	/**
	 * 获取 session 锁（供外部需要原子操作时使用）
	 */
	public ReentrantLock getLock() {
		return lock;
	}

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
		lock.lock();
		try {
			this.redPlayerID = redPlayer;
		} finally {
			lock.unlock();
		}
	}
	
	public void setBlackPlayerID(UUID blackPlayer) {
		lock.lock();
		try {
			this.blackPlayerID = blackPlayer;
		} finally {
			lock.unlock();
		}
	}

	/**
	 * 获取棋盘历史（返回不可变副本）
	 */
	public List<FENCode> getBoardHistory() {
		lock.lock();
		try {
			return List.copyOf(boardHistory);
		} finally {
			lock.unlock();
		}
	}
	
	/**
	 * 获取当前棋盘历史大小（无需复制）
	 */
	public int getBoardHistorySize() {
		lock.lock();
		try {
			return boardHistory.size();
		} finally {
			lock.unlock();
		}
	}
	
	public Board getBoard() {
		return board;  // Board 内部操作需要在持有 session lock 时进行
	}
	
	public Side getCurrentSide() {
		lock.lock();
		try {
			return boardHistory.size() % 2 == 1 ? Side.RED : Side.BLACK;
		} finally {
			lock.unlock();
		}
	}
	
	public UUID getCurrentPlayerID() {
		lock.lock();
		try {
			return getCurrentSideInternal() == Side.RED ? redPlayerID : blackPlayerID;
		} finally {
			lock.unlock();
		}
	}
	
	// 内部方法，假设已持有锁
	private Side getCurrentSideInternal() {
		return boardHistory.size() % 2 == 1 ? Side.RED : Side.BLACK;
	}

	/**
	 * 获取走棋历史（返回不可变副本）
	 */
	public List<MoveOnBoardNotated> getMovesHistory() {
		lock.lock();
		try {
			return List.copyOf(movesHistory);
		} finally {
			lock.unlock();
		}
	}

	/**
	 * 执行走棋（线程安全）
	 */
	public MoveOnBoardNotated move(MoveOnBoard m) {
		lock.lock();
		try {
			MoveOnBoardNotated mot = board.move(m);
			boardHistory.add(new FENCode(board));
			movesHistory.add(mot);
			return mot;
		} finally {
			lock.unlock();
		}
	}
	
	public boolean isPlayerInSession(UUID playerID) {
		return playerID.equals(redPlayerID) || playerID.equals(blackPlayerID);
	}

	/**
	 * 悔棋（线程安全）
	 */
	public boolean undo(UUID playerID) {
		lock.lock();
		try {
			Side sideToMove = getCurrentSideInternal();
			if (!isPlayerInSession(playerID))
				return false;
			int delta = 0;
			if ((sideToMove == Side.RED && !playerID.equals(redPlayerID)) ||
				(sideToMove == Side.BLACK && !playerID.equals(blackPlayerID)))
				delta = 1;
			else delta = 2;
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
		} finally {
			lock.unlock();
		}
	}

	public void resign(UUID playerId) {
		lock.lock();
		try {
			if (isPlayerInSession(playerId)) {
				actionHistory.add(new DoResign(playerId));
			}
		} finally {
			lock.unlock();
		}
	}
}
