package core;

import session.Session;

public class FENCode {
    private String data;
    private static final String INITIAL_FEN_STRING = 
        "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR w - - 0 1";
    private static final String INITIAL_FEN_STRING_BLACK_FIRST = 
        "rnbakabnr/9/1c5c1/p1p1p1p1p/9/9/P1P1P1P1P/1C5C1/9/RNBAKABNR b - - 0 1";
    private static final String EMPTY_FEN_STRING = 
        "9/9/9/9/9/9/9/9/9/9 w - - 0 1";
    public static FENCode INITIAL_CODE;
    public static FENCode INITIAL_CODE_BLACK_FIRST;
    public static FENCode EMPTY_CODE;
    
    static {
        INITIAL_CODE = new FENCode();
        INITIAL_CODE.data = INITIAL_FEN_STRING;
        
        INITIAL_CODE_BLACK_FIRST = new FENCode();
        INITIAL_CODE_BLACK_FIRST.data = INITIAL_FEN_STRING_BLACK_FIRST;
        
        EMPTY_CODE = new FENCode();
        EMPTY_CODE.data = EMPTY_FEN_STRING;
    }

    private FENCode() {}

    public FENCode (FENCode other) {
        this.data = other.data;
    }
    public FENCode (String data) {
        setData(data);
    }
    public void setData (String data) {
        data = data.replaceAll ("\\s+", " ").trim ();
        if (isValid (data))
            this.data = data;
        else throw new IllegalArgumentException ("Invalid FEN code string.");
    }


    public FENCode (Board b) {
        this (b, Side.RED, 0);
    }
    public FENCode (Board b, Side sideToMove) {
        this (b, sideToMove, 0);
    }
    public FENCode (Board b, Side sideToMove, int halfMoveNumber) {
        StringBuilder sb = new StringBuilder();
        for (int y = 0; y < Board.HEIGHT; y++) {
            int eCnt = 0;
            for (int x = 0; x < Board.WIDTH; x++) {
                PieceOnBoard pob = b.at (x, y);
                if (pob == null) {
                    eCnt++;
                } else {
                    if (eCnt > 0) {
                        sb.append (eCnt);
                        eCnt = 0;
                    }
                    sb.append (encodePiece (pob));
                }
            }
            if (eCnt > 0)
                sb.append (eCnt);
            if (y != Board.HEIGHT - 1)
                sb.append ("/");
        }
        sb.append (sideToMove == Side.RED ? " w - - " : " b - - ");
        sb.append (halfMoveNumber + " " + (halfMoveNumber / 2 + 1));
        this.data = sb.toString();
    }
    public FENCode (Session session) {
        this (session.getBoard(), session.getCurrentSide(),
            session.getBoardHistory().size () - 1);
    }
    public static FENCode encode (Board board, Side sideToMove, int halfMoveNumber) {
        return new FENCode (board, sideToMove, halfMoveNumber);
    }
    public static FENCode encode (Board board) {
        return new FENCode (board);
    }
    @Override
    public String toString () {
        return data;
    }
    public String toStringLayoutOnly () {
        return data.split(" ")[0] + " " + (data.split(" ")[1]);
    }
    public String toStringLayoutOnly (Side sideToMove) {
        return data.split(" ")[0] + " " + (sideToMove == Side.RED ? "w" : "b");
    }

    public void fixSide (Side sideToMove) {
        var parts = data.split (" ");
        if (parts.length >= 2) {
            parts[1] = sideToMove == Side.RED ? "w" : "b";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                sb.append (parts[i]);
                if (i != parts.length - 1)
                    sb.append (" ");
            }
            data = sb.toString();
        }
    }

    public void decodeToBoard (Board board) {
        if (board == null)
            throw new IllegalArgumentException ("Board cannot be null.");
        
        // 先清空棋盘
        for (int x = 0; x < Board.WIDTH; x++) {
            for (int y = 0; y < Board.HEIGHT; y++) {
                board.getBoard()[x][y] = null;
            }
        }
        
        // 分离棋盘部分（FEN 格式: 棋盘 走子方 ... ）
        String boardPart = data.split(" ")[0];
        var rows = boardPart.split("/");
        
        PieceOnBoard[] redOnBoards = board.redOnBoards;
        PieceOnBoard[] blackOnBoards = board.blackOnBoards;
        // 清空棋子数组
        for (int i = 0; i < redOnBoards.length; i++) redOnBoards[i] = null;
        for (int i = 0; i < blackOnBoards.length; i++) blackOnBoards[i] = null;
        
        int rcnt = 0, bcnt = 0;
        for (int y = 0; y < Board.HEIGHT && y < rows.length; y++) {
            int x = 0;
            for (char c : rows[y].toCharArray()) {
                if (Character.isDigit(c)) {
                    x += Integer.parseInt(c + "");
                } else if (Character.isLetter(c)) {
                    PieceOnSide pos = decodePiece (c);
                    if (pos != null && x < Board.WIDTH) {
                        board.getBoard()[x][y] = new PieceOnBoard (
                            board, pos.T, pos.getSide(), x, y
                        );
                        if (pos.getSide() == Side.RED) {
                            if (rcnt < redOnBoards.length)
                                redOnBoards[rcnt++] = board.getBoard()[x][y];
                        } else {
                            if (bcnt < blackOnBoards.length)
                                blackOnBoards[bcnt++] = board.getBoard()[x][y];
                        }
                    }
                    x++;
                }
            }
        }
        board.code = new FENCode(this);
    }
    public Board decode () {
        Board board = new Board();
        decodeToBoard(board);
        return board;
    }
    public static Board decode (FENCode code) {
        return code.decode ();
    }
    public static void decodeToBoard (Board board, FENCode code) {
        code.decodeToBoard (board);
    }

    public boolean isValid (String data) {
        if (data == null || data.isEmpty()) return false;
        data = data.trim ();
        var rows = data.split("/");
        if (rows.length != 10) return false;
        var args = rows[9].trim().split(" ");
        rows[9] = args[0];
        int count[] = new int[52];
        for (String r : rows) {
            int x = 0;
            for (char c : r.toCharArray()) {
                if (Character.isDigit(c)) {
                    x += Integer.parseInt(c + "");
                } else if (Character.isLetter(c)) {
                    count[Character.isUpperCase (c) ? c - 'A' + 26 : c - 'a']++;
                    x++;
                } else {
                    return false;
                }
            }
            // 使用硬编码值 9，避免引用 Board.WIDTH 导致循环依赖
            if (x != 9) return false;
        }
        for (char c = 'A'; c <= 'z'; c++) {
            if (!Character.isLetter(c)) continue;
            PieceOnSide pos = decodePiece (c);
            int cnt = count[Character.isUpperCase (c) ? c - 'A' + 26 : c - 'a'];
            if (pos == null) {
                if (cnt == 0) continue;
                else return false;
            }
            int cps = pos.T.COUNT_PER_SIDE;
            if (cnt > cps) return false;
        }
        if (args.length != 6) return false;
        if (args[1].length() != 1 || !("wbr".contains (args[1])))
            return false;
        return true;
    }

    public static PieceOnSide decodePiece (char c) {
        // rnbakcp 车马象士将炮兵
        Piece pieceType = switch (Character.toLowerCase(c)) {
            case 'r' -> Chariot.$;
            case 'n' -> Horse.$;
            case 'b' -> Elephant.$;
            case 'a' -> Advisor.$;
            case 'k' -> General.$;
            case 'c' -> Cannon.$;
            case 'p' -> Soldier.$;
            default -> null;
        };
        
        if (pieceType == null) {
            return null;  // 返回 null 而不是 new PieceOnSide(null, ...)
        }
        
        return new PieceOnSide(pieceType, Character.isUpperCase(c) ? Side.RED : Side.BLACK);
    }
    public static char encodePiece (PieceOnSide pos) {
        char c = switch (pos.T.getClass().getSimpleName()) {
            case "Chariot" -> 'r';
            case "Horse" -> 'n';
            case "Elephant" -> 'b';
            case "Advisor" -> 'a';
            case "General" -> 'k';
            case "Cannon" -> 'c';
            case "Soldier" -> 'p';
            default -> '?';
        };
        return pos.getSide () == Side.RED ? Character.toUpperCase(c) : c;
    }

    @Override
    protected Object clone() {
        return new FENCode(this);
    }
}
