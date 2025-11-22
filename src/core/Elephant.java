package core;

import java.util.ArrayList;

public abstract class Elephant extends Piece {

    public Elephant() {
		super();
		this.symbolBlack = '象';
		this.symbolRed = '相';
    }
	static final Elephant $ = new Elephant() {};
	
	public ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-2, -2}, {-2, 2}, {2, -2}, {2, 2}
		};
		for (int[] dt : delta) {
			int u = pob.x + dt[0];
			int v = pob.y + dt[1];
			Location mid = new Location ((u + pob.x) >> 1, (v + pob.y) >> 1);
			if (Board.inSideBounds (pob.side, u, v)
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
