package core;

import java.util.ArrayList;

public final class Advisor extends Piece {
    private Advisor() {
        super('士', '仕', 'a', 'A', 2, false);
    }
	public static final Advisor $ = new Advisor();

	@Override
	protected ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-1, -1}, {-1, 1}, {1, -1}, {1, 1}
		}; 
		for (int[] dt : delta) {
			int u = pob.x + dt[0];
			int v = pob.y + dt[1];
			if (Board.inPalaceBounds (pob.side, u, v)) {
				PieceOnBoard p = pob.board.at (u, v);
				if (p == null || p.getSide() != pob.side) {
					dests.add (new Location (u, v));
				}
			}
		}
		return dests;
	}
}
