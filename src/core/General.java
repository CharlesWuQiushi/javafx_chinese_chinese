package core;

public abstract class General extends Piece {
	public General() {
		super();
		this.symbolBlack = '將';
		this.symbolRed = '帥';
	}
	static final General $ = new General() {};
	
	public java.util.ArrayList<Location> legalDests(PieceOnBoard pob) {
		java.util.ArrayList<Location> dests = new java.util.ArrayList<>();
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
		return dests;
	}
}
