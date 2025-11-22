package core;

public class General extends Piece {
	public General(Side side, Location location) {
		super(side, location);
	}
	public General(Side side, int x, int y) {
		super(side, x, y);
	}

	@Override
	public char toSymbol () {
		return side == Side.BLACK ? '將' : '帥';
	}

	@Override
	public java.util.ArrayList<Location> legalDests(Board board) {
		if (!board.at (x, y).equals (this)) {
			return null;
		}
		java.util.ArrayList<Location> dests = new java.util.ArrayList<>();
		int delta[][] = {
			{-1, 0}, {1, 0}, {0, -1}, {0, 1}
		};
		for (int[] dt : delta) {
			int u = this.x + dt[0];
			int v = this.y + dt[1];
			if (Board.inPalaceBounds (this.side, u, v)) {
				Piece p = board.at (u, v);
				if (p == null || p.getSide() != this.side) {
					dests.add (new Location (u, v));
				}
			}
		}
		return dests;
	}
}
