package core;

public enum Verdict {
	ONGOING("", false, false),
	CHECK("将军", false, false),
	CHECKMATE("将死", true, true),
	STALEMATE("困毙", true, false),
	SUICIDE("自杀", true, false),
	THREEFOLD_REPETITION("长打", true, false);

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
		Verdict result;
		Side side = move.piece.side, oppSide = side.opposite();
		board.enforcedMove(move);
		if (isOnCheck(board, side)){
			result = SUICIDE;
		} else if (isOnCheck(board, oppSide)) {
			result = isStale (board, oppSide) ? CHECKMATE : CHECK;
		} else {
			result = isStale (board, oppSide) ? STALEMATE : ONGOING;
		}
		board.withdrawEnforcedMove();
		return result;
	}

	public static boolean isStale (Board board, Side side) {
		var pobs = board.getOnBoardPieces(side);
		for (var pob : pobs) {
			var dests =	pob.legalDests ();
			for (var d : dests) {
				boolean result;
				board.enforcedMove(new Move (pob, d));
				result = isOnCheck (board, side);
				board.withdrawEnforcedMove();
				if (!result) return false;
			}
		}
		return true;
	}
	public static boolean isOnCheck (Board board, Side side) {
		Side oppSide = side.opposite();
		var locs = board.findLocation(General.$, side);
		if (locs.isEmpty()) return false;
		var loc = locs.get(0);
		var pobs = board.getOnBoardPieces(oppSide);
		for (var pob : pobs) {
			var dests =	pob.legalDests ();
			for (var d : dests)
				if (d.equals (loc))
					return true;
		}
		return false;
	}
}
