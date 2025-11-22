package core;

import java.util.ArrayList;

public class Elephant extends Piece {

    public Elephant(Side side, Location location) {
        super(side, location);
    }
    public Elephant(Side side, int x, int y) {
        super(side, x, y);
    }

    @Override
    public char toSymbol () {
        return side == Side.BLACK ? '象' : '相';
    }

	@Override
	public ArrayList<Location> legalDests(Board board) {
		if (!board.at (x, y).equals (this)) {
			return null;
		}
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-2, -2}, {-2, 2}, {2, -2}, {2, 2}
		};
		for (int[] dt : delta) {
			int u = this.x + dt[0];
			int v = this.y + dt[1];
			Location mid = new Location ((u + this.x) >> 1, (v + this.y) >> 1);
			if (Board.inSideBounds (this.side, u, v)
				&& board.at (mid.x, mid.y) == null) {
				Piece p = board.at (u, v);
				if (p == null || p.getSide() != this.side) {
					dests.add (new Location (u, v));
				}
			}
		}
		return dests;
	}
}
