package core;

import java.util.ArrayList;

public class Advisor extends Piece {
    public Advisor(Side side, Location location) {
        super(side, location);
    }
    public Advisor(Side side, int x, int y) {
        super(side, x, y);
    }

    @Override
    public char toSymbol () {
        return side == Side.BLACK ? '士' : '仕';
    }

	@Override
	public ArrayList<Location> legalDests(Board board) {
        if (!board.at (x, y).equals (this)) {
            return null;
        }
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-1, -1}, {-1, 1}, {1, -1}, {1, 1}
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
