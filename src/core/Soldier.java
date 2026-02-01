package core;

import java.util.ArrayList;

public final class Soldier extends Piece {
	private Soldier () {
		super('卒', '兵', 'p', 'P', 5, true);
    }
	public static final Soldier $ = new Soldier();

	@Override
	protected ArrayList<Location> legalDests(PieceOnBoard pob) {
		final Board board = pob.board;
		ArrayList<Location> dests = new ArrayList<>();
		int forward = (pob.side == Side.RED) ? -1 : 1;
		int u = pob.x;
		int v = pob.y + forward;
		if (Board.inBounds(u, v)) {
			PieceOnBoard p = board.at (u, v);
			if (p == null || p.getSide() != pob.side) {
				dests.add (new Location (u, v));
			}
		}

		if (!Board.inSideBounds (pob.side, pob.x, pob.y)) {
			int[][] deltas = { {-1, 0}, {1, 0} };
			for (int[] dt : deltas) {
				u = pob.x + dt[0];
				v = pob.y + dt[1];
				if (Board.inBounds(u, v)) {
					PieceOnBoard p = board.at (u, v);
					if (p == null || p.getSide() != pob.side) {
						dests.add (new Location (u, v));
					}
				}
			}
		}
		return dests;
	}
}
