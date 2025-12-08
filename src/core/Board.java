package core;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import session.Session;

public class Board {
    final public static int WIDTH = 9;
    final public static int HEIGHT = 10;
    final public static int SIDE_HEIGHT = 5;
    final public static int PALACE_LEFT = 3;
    final public static int PALACE_RIGHT = 5;
    final public static int PALACE_HEIGHT = 3;
    final public static int PIECES_PER_SIDE = 16;

    // 使用 FENCode 中已经初始化好的常量，避免循环依赖
    public static FENCode INITIAL_CODE;
    
    static {
        // 在 Board 的静态块中引用 FENCode.INITIAL_CODE
        // 此时 FENCode 的静态初始化已经完成（因为 FENCode 不依赖 Board 的静态字段）
        INITIAL_CODE = FENCode.INITIAL_CODE;
    }

    protected PieceOnBoard[][] board;
    protected PieceOnBoard[] redOnBoards, blackOnBoards;
    protected FENCode code;

    private boolean locked = false;
    private Move enforcedMove = null;
    private PieceOnBoard enforcedCaptured = null;


    public Board () {
        this.board = new PieceOnBoard[WIDTH][HEIGHT];
        this.blackOnBoards = new PieceOnBoard[PIECES_PER_SIDE];
        this.redOnBoards = new PieceOnBoard[PIECES_PER_SIDE];
        this.code = FENCode.EMPTY_CODE;
    }
    public Board (Board board) {
        this.board = new PieceOnBoard[WIDTH][HEIGHT];
        this.blackOnBoards = new PieceOnBoard[PIECES_PER_SIDE];
        this.redOnBoards = new PieceOnBoard[PIECES_PER_SIDE];
        int bcnt = 0, rcnt = 0;
        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                PieceOnBoard pob = board.at(x, y);
                if (pob == null) continue;
                this.board[x][y] = pob.cloneToBoard(this);
                if (pob.getSide() == Side.BLACK) {
                    this.blackOnBoards[bcnt++] = this.board[x][y];
                } else {
                    this.redOnBoards[rcnt++] = this.board[x][y];
                }
            }
        }
        this.code = board.code;
    }
    public Board (FENCode fen) {
        // 必须先初始化数组，否则 decodeToBoard 会报 NullPointerException
        this.board = new PieceOnBoard[WIDTH][HEIGHT];
        this.blackOnBoards = new PieceOnBoard[PIECES_PER_SIDE];
        this.redOnBoards = new PieceOnBoard[PIECES_PER_SIDE];
        fen.decodeToBoard(this);
    }
    public void init () {
        INITIAL_CODE.decodeToBoard (this);
    }

    public PieceOnBoard at (int x, int y) {
        if (!inBounds(x, y)) return null;
        return board[x][y];
    }
    public PieceOnBoard at (Location loc) {
        return at (loc.x, loc.y);
    }
    public PieceOnBoard[][] getBoard () {
        return board;
    }
    public ArrayList<PieceOnBoard> getOnBoardPieces() {
        ArrayList<PieceOnBoard> pieces = getOnBoardPieces(Side.RED);
        pieces.addAll(getOnBoardPieces(Side.BLACK));
        return pieces;
    }
    public ArrayList<PieceOnBoard> getOnBoardPieces(Side side) {
        ArrayList<PieceOnBoard> pieces = new ArrayList<>();
        for (var pob : getSidePiecesArray(side))
            if (pob != null && pob.isAlive())
                pieces.add(pob);
        return pieces;
    }
    public PieceOnBoard[] getSidePiecesArray(Side side) {
        return side == Side.RED ? redOnBoards : blackOnBoards;
    }
    public ArrayList<Location> findLocation (Piece T, Side side) {
        ArrayList<Location> locs = new ArrayList <>();
        for (int x = 0; x < WIDTH; x++) {
            for (int y = 0; y < HEIGHT; y++) {
                PieceOnBoard pob = at(x, y);
                if (pob != null && pob.T == T && pob.side == side)
                    locs.add(new Location(x, y));
            }
        }
        return locs;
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

    public ArrayList<MoveOnBoard> legalMoves () {
        var moves = new ArrayList<MoveOnBoard>();
        for (var row : board)
            for (var pob : row) {
                if (pob == null) continue;
                var dests = pob.legalDests();
                for (var d : dests)
                    moves.add (new MoveOnBoard (pob, d));
            }
        return moves;
    }

    public MoveOnBoardNotated move (MoveOnBoard mob) {
        if (locked) {
            throw new IllegalStateException ("Board is locked due to an enforced move. Withdraw the enforced move first.");
        }
        if (mob.boardCode != code) {
            throw new IllegalArgumentException("Board code does not correspond to move's board code.");
        }
        var mobt = new MoveOnBoardNotated (at (mob.from), mob.to);
        move (mob.from.x, mob.from.y, mob.to.x, mob.to.y);
        code = new FENCode (this);
        return mobt;
    }

    private PieceOnBoard move (int fx, int fy, int tx, int ty) {
        PieceOnBoard pob = at (fx, fy), captured = at (tx, ty);
        board[tx][ty] = pob;
        board[fx][fy] = null;
        if (captured != null)
            captured.alive = false;
        pob.x = tx;
        pob.y = ty;
        return captured;
    }
    protected void enforcedMove (Move move) {
        var fx = move.from.x;
        var fy = move.from.y;
        var tx = move.to.x;
        var ty = move.to.y;
        if (!inBounds(fx, fy) || !inBounds(tx, ty)) {
            throw new IllegalArgumentException ("Move locations out of bounds.");
        }
        PieceOnBoard pob = at (fx, fy);
        if (pob == null) {
            throw new IllegalArgumentException ("No piece at the from location.");
        }
        if (move.piece != pob) {
            throw new IllegalArgumentException ("Move piece does not match the piece on board.");
        }
        locked = true;
        enforcedMove = move;
        enforcedCaptured = move (fx, fy, tx, ty);
    }
    protected void withdrawEnforcedMove () {
        if (enforcedMove == null) {
            throw new IllegalStateException ("No enforced move to withdraw.");
        }
        var fx = enforcedMove.from.x;
        var fy = enforcedMove.from.y;
        var tx = enforcedMove.to.x;
        var ty = enforcedMove.to.y;
        move (tx, ty, fx, fy);
        if (enforcedCaptured != null) {
            enforcedCaptured.alive = true;
            board[tx][ty] = enforcedCaptured;
        }
        locked = false;
        enforcedMove = null;
        enforcedCaptured = null;
    }

    public Board clone () {
        return new Board (this);
    }
}
