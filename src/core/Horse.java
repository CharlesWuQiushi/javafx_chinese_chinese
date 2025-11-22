package core;

import java.util.ArrayList;

public class Horse extends Piece {
	public Horse () {
		super();
		this.symbolBlack = '馬';
		this.symbolRed = '马';
    }
	static final Horse $ = new Horse() {};
	
	public ArrayList<Location> legalDests(PieceOnBoard pob) {
		if (!pob.board.at (pob.x, pob.y).equals (pob)) {
			return null;
		}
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
			if (pob.board.inBounds (u, v)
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
