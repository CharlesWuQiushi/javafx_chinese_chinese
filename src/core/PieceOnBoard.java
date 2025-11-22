package core;

import java.util.ArrayList;

public class PieceOnBoard {
    protected final Board board;
    protected final Piece T;
    protected int x, y;
    protected Side side;

    public PieceOnBoard(Board board, Piece T, Side side, int x, int y) {
        this.board = board;
        this.T = T;
        this.x = x;
        this.y = y;
        this.side = side;
    }

    public PieceOnBoard(Board board, Piece T, Side side, Location loc) {
        this.board = board;
        this.T = T;
        this.x = loc.x;
        this.y = loc.y;
        this.side = side;
    }

    public Side getSide() {
        return side;
    }
    public Location getLoc() {
        return new Location(x, y);
    }
    public Piece getPieceT() {
        return T;
    }

    public ArrayList<Location> legalDests() {
        return T.legalDests(this);
    }
    public PieceOnBoard cloneToBoard (Board _board) {
        return new PieceOnBoard (_board, this.T, this.side, this.x, this.y);
    }
}
