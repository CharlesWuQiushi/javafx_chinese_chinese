package core;

import java.util.ArrayList;

public enum Verdict {
	ONGOING(""),
	CHECK("将军"),
	CHECKMATE("将死"),
	STALEMATE("困毙"),
	SUICIDE("自杀"),
	PERPETUAL_CHECK("长打");

	private String readable;
	@Override
	public String toString () {
		return readable;
	}
	Verdict (String readable) {
		this.readable = readable;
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
		var pobs = board.getOnBoardPieces(side);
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
