package core;

import java.util.ArrayList;

public class Chariot extends Piece {

    public Chariot(Side side, Location location) {
        super(side, location);
    }
    public Chariot(Side side, int x, int y) {
        super(side, x, y);
    }

    @Override
    public char toSymbol () {
        return side == Side.BLACK ? '車' : '俥';
    }

    @Override
    public ArrayList<Location> legalDests(Board board) {
        if (!board.at (x, y).equals (this)) {
            return null;
        }
        ArrayList<Location> dests = new ArrayList<>();
        int u, v;
        int delta[][] = {
            {-1, 0}, {1, 0}, {0, -1}, {0, 1}
        };
        for (int[] dt : delta) {
            u = this.x + dt[0];
            v = this.y + dt[1];
            while (Board.inBounds(u, v)) {
                Piece p = board.at (u, v);
                if (p == null) {
                    dests.add (new Location (u, v));
                } else {
                    if (p.getSide() != this.side) {
                        dests.add (new Location (u, v));
                    }
                    break;
                }
                u += dt[0];
                v += dt[1];
            }
        }
        return dests;
    }
}
