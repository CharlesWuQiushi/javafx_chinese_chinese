package core;

import java.util.ArrayList;
import java.util.Objects;

public class Board {
    final public static int WIDTH = 9;
    final public static int HEIGHT = 10;
    final public static int SIDE_HEIGHT = 5;
    final public static int PALACE_LEFT = 3;
    final public static int PALACE_RIGHT = 5;
    final public static int PALACE_HEIGHT = 3;

    protected PieceOnBoard[][] board;
    protected PieceOnBoard[] onboardPieces;

    public Board () {
        this.board = new PieceOnBoard[9][10];
    }

    public void init () {
        board[0][0] = new PieceOnBoard (this, Chariot.$, Side.BLACK, 0, 0);
        board[1][0] = new PieceOnBoard (this, Horse.$, Side.BLACK, 1, 0);
        board[2][0] = new PieceOnBoard (this, Elephant.$, Side.BLACK, 2, 0);
        board[3][0] = new PieceOnBoard (this, Advisor.$, Side.BLACK, 3, 0);
        board[4][0] = new PieceOnBoard (this, General.$, Side.BLACK, 4, 0);
        board[5][0] = new PieceOnBoard (this, Advisor.$, Side.BLACK, 5, 0);
        board[6][0] = new PieceOnBoard (this, Elephant.$, Side.BLACK, 6, 0);
        board[7][0] = new PieceOnBoard (this, Horse.$, Side.BLACK, 7, 0);
        board[8][0] = new PieceOnBoard (this, Chariot.$, Side.BLACK, 8, 0);

        board[1][2] = new PieceOnBoard (this, Cannon.$, Side.BLACK, 1, 2);
        board[7][2] = new PieceOnBoard (this, Cannon.$, Side.BLACK, 7, 2);

        board[0][3] = new PieceOnBoard (this, Soldier.$, Side.BLACK, 0, 3);
        board[2][3] = new PieceOnBoard (this, Soldier.$, Side.BLACK, 2, 3);
        board[4][3] = new PieceOnBoard (this, Soldier.$, Side.BLACK, 4, 3);
        board[6][3] = new PieceOnBoard (this, Soldier.$, Side.BLACK, 6, 3);
        board[8][3] = new PieceOnBoard (this, Soldier.$, Side.BLACK, 8, 3);

        board[0][9] = new PieceOnBoard (this, Chariot.$, Side.RED, 0, 9);
        board[1][9] = new PieceOnBoard (this, Horse.$, Side.RED, 1, 9);
        board[2][9] = new PieceOnBoard (this, Elephant.$, Side.RED, 2, 9);
        board[3][9] = new PieceOnBoard (this, Advisor.$, Side.RED, 3, 9);
        board[4][9] = new PieceOnBoard (this, General.$, Side.RED, 4, 9);
        board[5][9] = new PieceOnBoard (this, Advisor.$, Side.RED, 5, 9);
        board[6][9] = new PieceOnBoard (this, Elephant.$, Side.RED, 6, 9);
        board[7][9] = new PieceOnBoard (this, Horse.$, Side.RED, 7, 9);
        board[8][9] = new PieceOnBoard (this, Chariot.$, Side.RED, 8, 9);

        board[1][7] = new PieceOnBoard (this, Cannon.$, Side.RED, 1, 7);
        board[7][7] = new PieceOnBoard (this, Cannon.$, Side.RED, 7, 7);

        board[0][6] = new PieceOnBoard (this, Soldier.$, Side.RED, 0, 6);
        board[2][6] = new PieceOnBoard (this, Soldier.$, Side.RED, 2, 6);
        board[4][6] = new PieceOnBoard (this, Soldier.$, Side.RED, 4, 6);
        board[6][6] = new PieceOnBoard (this, Soldier.$, Side.RED, 6, 6);
        board[8][6] = new PieceOnBoard (this, Soldier.$, Side.RED, 8, 6);
    }

    public PieceOnBoard at (int x, int y) {
        if (board.length <= x || board[x].length <= y) return null;
        return board[x][y];
    }
    public PieceOnBoard at (Location loc) {
        return at (loc.x, loc.y);
    }
    public PieceOnBoard[][] getBoard () {
        return board;
    }

    public static boolean inBounds (Location loc) {
        return loc.x >= 0 && loc.x < WIDTH && loc.y >= 0 && loc.y < HEIGHT;
    }
    public static boolean inBounds (int x, int y) {
        return inBounds(new Location(x, y));
    }
    public static boolean inSideBounds (Side side, Location loc) {
        if (!inBounds (loc)) {
            return false;
        }
        return side == Side.BLACK ? loc.y < SIDE_HEIGHT : loc.y >= HEIGHT - SIDE_HEIGHT;
    }
    public static boolean inSideBounds (Side side, int x, int y) {
        return inSideBounds (side, new Location (x, y));
    }
    public static boolean inPalaceBounds (Side side, Location loc) {
        if (!inBounds (loc)) {
            return false;
        }
        if (loc.x < PALACE_LEFT || loc.x > PALACE_RIGHT) {
            return false;
        }
        if (side == Side.BLACK) {
            return loc.y < PALACE_HEIGHT;
        } else {
            return loc.y >= HEIGHT - PALACE_HEIGHT;
        }
    }
    public static boolean inPalaceBounds (Side side, int x, int y) {
        return inPalaceBounds (side, new Location (x, y));
    }

    public Board copy () {
        Board _board = new Board ();
        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                PieceOnBoard pob = this.at (x, y);
                if (pob != null) {
                    _board.board[x][y] = pob.cloneToBoard(_board);
                }
            }
        }
        return _board;
    }
    public Object move (PieceOnBoard piece, Location dest) {
        if (piece == null || piece.board != this || dest == null)
            return false;
        var legalDests = piece.legalDests();
        if (!legalDests.contains (dest))
            return false;
        PieceOnBoard captured = at (dest);
        Location from = piece.getLoc();
        board[piece.x][piece.y] = null;
        piece.x = dest.x;
        piece.y = dest.y;
        board[dest.x][dest.y] = piece;
        return new Move (piece.getPieceT(), piece.side, from,
            dest, captured != null ? captured.getPieceT() : null);
    }
}
