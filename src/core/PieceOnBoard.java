package core;

import java.util.ArrayList;

public class PieceOnBoard extends PieceOnSide {
    protected final Board board;
    protected int x, y;
    protected boolean alive;

    public PieceOnBoard(Board board, Piece T, Side side, int x, int y) {
        super (T, side);
        this.board = board;
        this.x = x;
        this.y = y;
        this.alive = true;
    }

    public PieceOnBoard(Board board, Piece T, Side side, Location loc) {
        super (T, side);
        this.board = board;
        this.x = loc.x;
        this.y = loc.y;
        this.alive = true;
    }

    public Side getSide() {
        return side;
    }
    public Location getLocation() {
        return new Location(x, y);
    }
    public boolean isAlive() {
        return alive;
    }

    protected ArrayList<Location> legalDests() {
        return T.legalDests(this);
    }
    public ArrayList<MoveOnBoard> legalMoves() {
        ArrayList<MoveOnBoard> moves = new ArrayList<>();
        for (Location dest : legalDests()) {
            moves.add (new MoveOnBoard(this, dest));
        }
        return moves;
    }

    public PieceOnBoard cloneToBoard (Board _board) {
        return new PieceOnBoard (_board, this.T, this.side, this.x, this.y);
    }

    public int getNumberOfFoulOnFile () {
        int result = 0;
        for (int v = 0; v < Board.HEIGHT; ++v) {
            var p = board.at(v, this.y);
            if (p != null && p.T == this.T && p.side == this.side)
                result++;
        }
        return result;
    }
    public int getPositionIndexOnFile () {
        int index = -1, count = 0;
        for (int v = 0; v < Board.HEIGHT; ++v) {
            var p = board.at(v, this.y);
            if (p != null && p.T == this.T && p.side == this.side) {
                ++count;
                if (p.x == this.x)
                    index = count;
            }
        }
        return side == Side.BLACK ? index : (count - index + 1);
    }
}
