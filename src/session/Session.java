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
		return history.size() % 2 == 1 ? Side.RED : Side.BLACK;
	}//红优先吧
	public Object move (Piece piece, Location dest) {
		Board board = getCurrentBoard();
		Board currentBoard = getCurrentBoard();
		Board newBoard = copyBoard(currentBoard);//20和21line可删是为了保准现在可以运行添加的
		//Object result = Board.move (piece, dest);这是原来的

		Piece newPiece = newBoard.at(piece.x, piece.y);
		if (newPiece == null) {
			return Boolean.FALSE; // 新棋盘上对应位置无棋子，移动失败
		}

		Object result = newBoard.move (newPiece, dest);
		if (result instanceof Move) {
			//history.add (board);
			history.add(newBoard);
		}
		return result;
	}
	public boolean undo () {
		if (history.isEmpty())
			return false;
		history.remove (history.size() - 1);
		return true;
	}
	//从这里开始也是，可以删除
	public Session() {
		history = new ArrayList<>();
		history.add(new Board()); // 初始棋盘作为历史的第一个元素
		status = Status.ONGOING; // 初始状态设为进行中
	}
	private Board copyBoard(Board original) {
		Board copy = new Board();
		Piece[][] originalBoard = original.getBoard();
		Piece[][] copyBoard = copy.getBoard();

		// 先清空新棋盘（原Board构造函数会初始化棋子，需清除）
		for (int x = 0; x < Board.WIDTH; x++) {
			for (int y = 0; y < Board.HEIGHT; y++) {
				copyBoard[x][y] = null;
			}
		}

		// 深拷贝每个棋子
		for (int x = 0; x < Board.WIDTH; x++) {
			for (int y = 0; y < Board.HEIGHT; y++) {
				Piece originalPiece = originalBoard[x][y];
				if (originalPiece != null&& originalPiece.isAlive()) {
					copyBoard[x][y] = copyPiece(originalPiece);
				}
			}
		}
		return copy;
	}

	// 辅助方法：深拷贝单个棋子（根据类型创建新实例）
	private Piece copyPiece(Piece original) {
		Side side = original.getSide();
		int x = original.x;
		int y = original.y;
		boolean isAlive = original.isAlive(); // 获取原始棋子的存活状态

		Piece copy = null;
		if (original instanceof General) {
			copy = new General(side, x, y);
		} else if (original instanceof Advisor) {
			copy = new Advisor(side, x, y);
		} else if (original instanceof Elephant) {
			copy = new Elephant(side, x, y);
		} else if (original instanceof Horse) {
			copy = new Horse(side, x, y);
		} else if (original instanceof Chariot) {
			copy = new Chariot(side, x, y);
		} else if (original instanceof Cannon) {
			copy = new Cannon(side, x, y);
		} else if (original instanceof Soldier) {
			copy = new Soldier(side, x, y);
		}

		// 关键修复：复制存活状态
		if (copy != null) {
			copy.alive = isAlive;
		}
		return copy;
	}
}
