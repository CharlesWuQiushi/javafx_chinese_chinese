package core;

import java.util.List;

public class Board {
    final public static int WIDTH = 9;
    final public static int HEIGHT = 10;
    final public static int SIDE_HEIGHT = 5;
    final public static int PALACE_LEFT = 3;
    final public static int PALACE_RIGHT = 5;
    final public static int PALACE_HEIGHT = 3;

    protected Piece[][] board;
    protected Piece[] onboardPieces;

    public Board () {
        this.board = new Piece[9][10];
        board[0][0] = new Chariot(Side.BLACK, 0, 0);
        board[1][0] = new Horse(Side.BLACK, 1, 0);
        board[2][0] = new Elephant(Side.BLACK, 2, 0);
        board[3][0] = new Advisor(Side.BLACK, 3, 0);
        board[4][0] = new General(Side.BLACK, 4, 0);
        board[5][0] = new Advisor(Side.BLACK, 5, 0);
        board[6][0] = new Elephant(Side.BLACK, 6, 0);
        board[7][0] = new Horse(Side.BLACK, 7, 0);
        board[8][0] = new Chariot(Side.BLACK, 8, 0);

        board[1][2] = new Cannon(Side.BLACK, 1, 2);
        board[7][2] = new Cannon(Side.BLACK, 7, 2);

        board[0][3] = new Soldier(Side.BLACK, 0, 3);
        board[2][3] = new Soldier(Side.BLACK, 2, 3);
        board[4][3] = new Soldier(Side.BLACK, 4, 3);
        board[6][3] = new Soldier(Side.BLACK, 6, 3);
        board[8][3] = new Soldier(Side.BLACK, 8, 3);

        board[0][9] = new Chariot(Side.RED, 0, 9);
        board[1][9] = new Horse(Side.RED, 1, 9);
        board[2][9] = new Elephant(Side.RED, 2, 9);
        board[3][9] = new Advisor(Side.RED, 3, 9);
        board[4][9] = new General(Side.RED, 4, 9);
        board[5][9] = new Advisor(Side.RED, 5, 9);
        board[6][9] = new Elephant(Side.RED, 6, 9);
        board[7][9] = new Horse(Side.RED, 7, 9);
        board[8][9] = new Chariot(Side.RED, 8, 9);

        board[1][7] = new Cannon(Side.RED, 1, 7);
        board[7][7] = new Cannon(Side.RED, 7, 7);

        board[0][6] = new Soldier(Side.RED, 0, 6);
        board[2][6] = new Soldier(Side.RED, 2, 6);
        board[4][6] = new Soldier(Side.RED, 4, 6);
        board[6][6] = new Soldier(Side.RED, 6, 6);
        board[8][6] = new Soldier(Side.RED, 8, 6);
    }

    public Piece at (int x, int y) {
        if (board.length <= x || board[x].length <= y) return null;
        return board[x][y];
    }
    public Piece at (Location loc) {
        return at (loc.x, loc.y);
    }
    public Piece[][] getBoard () {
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

    public Object move (Piece piece, Location dest) {
        /* if (!at (piece.getLocation()).equals (piece)) {
            return Boolean.FALSE;
        }
        if (!piece.legalDests(this).contains(dest)) {
            return Boolean.FALSE;
        }
        Move result = new Move(piece, dest, at (dest));
        board[piece.x][piece.y] = null;
        board[dest.x][dest.y] = piece;
        return result;*/
        if (!at (piece.getLocation()).equals (piece)) {
            return Boolean.FALSE;
        }
        List<Location> legalDests = piece.legalDests(this);
        if (legalDests == null || !legalDests.contains(dest)) {
            return Boolean.FALSE;
        }
        int fromX = piece.x;
        int fromY = piece.y;
        int toX = dest.x;
        int toY = dest.y;

        // 检查目标位置是否有棋子（被吃的棋子）
        Piece captured = board[toX][toY];

        // 执行移动：更新棋子位置
        board[fromX][fromY] = null;
        board[toX][toY] = piece;
        piece.x = toX;
        piece.y = toY;

        // 如果有被吃的棋子，标记为死亡（可选）
        if (captured != null) {
            captured.alive = false;
        }

        // 返回移动结果（包含被吃的棋子）
        return new Move(piece, dest, captured);
    }
}
