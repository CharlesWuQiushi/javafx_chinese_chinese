package core;

import java.util.ArrayList;

public abstract class Advisor extends Piece {
    public Advisor() {
        super();
		this.symbolBlack = '士';
		this.symbolRed = '仕';
    }
	static final Advisor $ = new Advisor() {};

	public ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-1, -1}, {-1, 1}, {1, -1}, {1, 1}
		};
		for (int[] dt : delta) {
			int u = pob.x + dt[0];
			int v = pob.y + dt[1];
			if (Board.inPalaceBounds (pob.side, u, v)) {
				var p = pob.board.at (u, v);
				if (p == null || p.getSide() != pob.side) {
					dests.add (new Location (u, v));
				}
			}
		}
		return dests;
	}
}
