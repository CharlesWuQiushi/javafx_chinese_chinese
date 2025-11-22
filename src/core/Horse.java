package core;

import java.util.ArrayList;

public class Horse extends Piece {
	public Horse(Side side, Location location) {
        super(side, location);
    }
    public Horse(Side side, int x, int y) {
        super(side, x, y);
    }

    @Override
    public char toSymbol () {
        return side == Side.BLACK ? '馬' : '马';
    }

	@Override
	public ArrayList<Location> legalDests(Board board) {
		if (!board.at (x, y).equals (this)) {
			return null;
		}
		ArrayList<Location> dests = new ArrayList<>();
		int delta[][] = {
			{-2, -1}, {-2, 1}, {2, -1}, {2, 1},
			{-1, -2}, {-1, 2}, {1, -2}, {1, 2}
		};
		for (int[] dt : delta) {
			int u = this.x + dt[0];
			int v = this.y + dt[1];
			Location mid;
			if (Math.abs (dt[0]) == 2) {
				mid = new Location (this.x + dt[0] / 2, this.y);
			} else {
				mid = new Location (this.x, this.y + dt[1] / 2);
			}
			if (Board.inBounds (u, v)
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
