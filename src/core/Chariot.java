package core;

import java.util.ArrayList;

public final class Chariot extends Piece {
    private Chariot () {
        super('車', '俥', 'r', 'R', 2, true);
    }
	public static final Chariot $ = new Chariot();

	@Override
    protected ArrayList<Location> legalDests(PieceOnBoard pob) {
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
