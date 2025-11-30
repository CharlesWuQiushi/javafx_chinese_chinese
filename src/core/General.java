package core;

import java.util.ArrayList;

public class General extends Piece {
	private General() {
		super('將', '帥', 'k', 'K', 1, true);
	}
	public static final General $ = new General();

	@Override
	protected ArrayList<Location> legalDests(PieceOnBoard pob) {
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-1, 0}, {1, 0}, {0, -1}, {0, 1}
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

		// 将帅对脸，可飞将。
		var locs = pob.board.findLocation($, pob.side.opposite());
		if (locs.isEmpty()) return dests;
		var loc = locs.get (0);
		if (loc.x != pob.x) return dests;
		boolean blocked = false;
		int y1 = Math.min (loc.y, pob.y);
		int y2 = Math.max (loc.y, pob.y);
		for (int y = y1 + 1; y < y2; y++)
			if (pob.board.at (pob.x, y) != null)
				return dests;
		dests.add (loc);
		return dests;
	}
}
