package core;

public class Soldier extends Piece {
	public Soldier(Side side, Location location) {
		super(side, location);
	}
	public Soldier(Side side, int x, int y) {
		super(side, x, y);
	}

	@Override
	public char toSymbol () {
		return side == Side.BLACK ? '卒' : '兵';
	}

	@Override
	public java.util.ArrayList<Location> legalDests(Board board) {
		if (!board.at (x, y).equals (this)) {
			return null;
		}
		java.util.ArrayList<Location> dests = new java.util.ArrayList<>();
		int forward = (this.side == Side.RED) ? -1 : 1;

		int u = this.x + forward;
		int v = this.y;
		if (Board.inBounds(u, v)) {
			Piece p = board.at (u, v);
			if (p == null || p.getSide() != this.side) {
				dests.add (new Location (u, v));
			}
		}

		if (!Board.inSideBounds (this.side, x, y)) {
			int[][] deltas = { {0, -1}, {0, 1} };
			for (int[] dt : deltas) {
				u = this.x;
				v = this.y + dt[1];
				if (Board.inBounds(u, v)) {
					Piece p = board.at (u, v);
					if (p == null || p.getSide() != this.side) {
						dests.add (new Location (u, v));
					}
				}
			}
		}
		return dests;
	}
}
