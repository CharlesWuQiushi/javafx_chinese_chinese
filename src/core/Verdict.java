package core;

public enum Verdict {
	ONGOING("", false, false),
	CHECK("将军", false, false),
	CHECKMATE("将死", true, true),
	STALEMATE("困毙", true, false),
	SUICIDE("自杀", true, false),
	PERPETUAL_CHECK("长打", true, false);

	public final String readable;
	public final boolean isTerminal;
	public final boolean isActorWinner;

	@Override
	public String toString () {
		return readable;
	}
	Verdict (String readable, boolean isTerminal, boolean isActorWinner) {
		this.readable = readable;
		this.isTerminal = isTerminal;
		this.isActorWinner = isActorWinner;
	}

	public static Verdict evaluate (Board board, Move move) {
		board.enforcedMove(move);
		Side side = move.piece.side;
		if (isSuicide(board, move)){
			return SUICIDE;
		} else if (isCheck(board, side)) {
			return isStalemate(board, side.opposite()) ? CHECKMATE : CHECK;
		} else {
			return isStalemate(board, side.opposite()) ? STALEMATE : ONGOING;
		}
	}

	public static boolean isStalemate (Board board, Side side) { // side使得对方无合法走法。
		var oppPobs = board.getOnBoardPieces(side.opposite());
		for (var pob : oppPobs) {
			var dests =	pob.legalDests ();
			for (var d : dests) {
				if (isSuicide(board, new Move (pob, d)))
					continue;
				return false;
			}
		}
		return true;
	}
	public static boolean isCheck (Board board, Side side) { // side对对方造成将军。
		Side oppSide = side.opposite();
		var locs = board.findLocation(General.$, oppSide);
		if (locs.isEmpty()) return false;
		var loc = locs.get(0);
		var pobs = board.getOnBoardPieces(side);
		for (var pob : pobs) {
			var dests =	pob.legalDests ();
			for (var d : dests)
				if (d.equals (loc))
					return true;
		}
		return false;
	}
	public static boolean isSuicide (Board board, Move move) {
		board.enforcedMove(move);
		boolean result = isCheck (board, move.piece.side.opposite());
		board.withdrawEnforcedMove();
		return result;
	}
}
