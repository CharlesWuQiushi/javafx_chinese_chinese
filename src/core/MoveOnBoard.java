package core;

public class MoveOnBoard extends Move {
	public final FENCode boardCode;
	public Verdict verdict;

	public MoveOnBoard (PieceOnBoard pob, Location to) {
		super (pob, to);
		final Board board = pob.board;
		boardCode = board.code;
		verdict = Verdict.evaluate(board, this);
		// HALF FINISHED TODO：长打的判定。session层面？
	}
}
