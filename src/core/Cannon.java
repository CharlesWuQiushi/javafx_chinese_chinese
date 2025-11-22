package core;

import java.util.ArrayList;

public abstract class Cannon extends Piece {

	public Cannon () {
		super();
		this.symbolBlack = '砲';
		this.symbolRed = '炮';
    }
	static final Cannon $ = new Cannon() {};

	public ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int u, v;
		int delta[][] = {
			{-1, 0}, {1, 0}, {0, -1}, {0, 1}
		};
		for (int[] dt : delta) {
			u = pob.x + dt[0];
			v = pob.y + dt[1];
			boolean jumped = false;
			while (Board.inBounds(u, v)) {
				PieceOnBoard p = pob.board.at (u, v);
				if (!jumped) {
					if (p == null) {
						dests.add (new Location (u, v));
					} else {
						jumped = true;
					}
				} else {
					if (p != null) {
						if (p.getSide() != pob.side) {
							dests.add (new Location (u, v));
						}
						break;
					}
				}
				u += dt[0];
				v += dt[1];
			}
		}
		return dests;
	}
}
