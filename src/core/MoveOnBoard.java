package core;

public class MoveOnBoard extends Move {
	protected final FENCode boardCode;
	protected final Verdict verdict;

	public MoveOnBoard (PieceOnBoard pob, Location to) {
		super (pob, to);
		final Board board = pob.board;
		boardCode = board.code;
		verdict = Verdict.evaluate(board, this);
		// TODO: 长打的判定。session层面？
	}
	public Verdict getVerdict () {
		return verdict;
	}
}
