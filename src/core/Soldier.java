package core;

import java.util.ArrayList;

public class Soldier extends Piece {
	public Soldier() {
		super ();
		this.symbolBlack = '卒';
		this.symbolRed = '兵';
	}
	static final Soldier $ = new Soldier() {};

	public ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int forward = (pob.side == Side.RED) ? -1 : 1;

		int u = pob.x + forward;
		int v = pob.y;
		if (Board.inBounds(u, v)) {
			PieceOnBoard p = pob.board.at (u, v);
			if (p == null || p.getSide() != pob.side) {
				dests.add (new Location (u, v));
			}
		}

		if (!Board.inSideBounds (pob.side, pob.x, pob.y)) {
			int[][] deltas = { {0, -1}, {0, 1} };
			for (int[] dt : deltas) {
				u = pob.x;
				v = pob.y + dt[1];
				if (Board.inBounds(u, v)) {
					PieceOnBoard p = pob.board.at (u, v);
					if (p == null || p.getSide() != pob.side) {
						dests.add (new Location (u, v));
					}
				}
			}
		}
		return dests;
	}
}
