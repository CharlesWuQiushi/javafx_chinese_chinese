package core;

import java.util.ArrayList;

public final class Horse extends Piece {
	private Horse () {
		super('馬', '傌', 'h', 'H', 2, false);
    }
	public static final Horse $ = new Horse();

	@Override
	protected ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-2, -1}, {-2, 1}, {2, -1}, {2, 1},
			{-1, -2}, {-1, 2}, {1, -2}, {1, 2}
		};
		for (int[] dt : delta) {
			int u = pob.x + dt[0];
			int v = pob.y + dt[1];
			Location mid;
			if (Math.abs (dt[0]) == 2) {
				mid = new Location (pob.x + dt[0] / 2, pob.y);
			} else {
				mid = new Location (pob.x, pob.y + dt[1] / 2);
			}
			if (Board.inBounds (u, v)
				&& pob.board.at (mid.x, mid.y) == null) {
				PieceOnBoard p = pob.board.at (u, v);
				if (p == null || p.getSide() != pob.side) {
					dests.add (new Location (u, v));
				}
			}
		}
		return dests;
	}
}
