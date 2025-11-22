package core;

import java.util.ArrayList;

public abstract class Chariot extends Piece {

    public Chariot () {
        super();
        this.symbolBlack = '車';
        this.symbolRed = '俥';
    }
	static final Chariot $ = new Chariot() {};

    public ArrayList<Location> legalDests(PieceOnBoard pob) {
        ArrayList<Location> dests = new ArrayList<>();
        int u, v;
        int delta[][] = {
            {-1, 0}, {1, 0}, {0, -1}, {0, 1}
        };
        for (int[] dt : delta) {
            u = pob.x + dt[0];
            v = pob.y + dt[1];
            while (Board.inBounds(u, v)) {
                PieceOnBoard p = pob.board.at (u, v);
                if (p == null) {
                    dests.add (new Location (u, v));
                } else {
                    if (p.getSide() != pob.side) {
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
