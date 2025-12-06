package core;

import session.Session;

public class FENCode {
	private String data;
	public final static FENCode INITIAL_CODE = Board.INITIAL_CODE;
	public final static FENCode EMPTY_CODE = new FENCode (
		"9/9/9/9/9/9/9/9/9/9 w - - 0 1"
	);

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

	public void decodeToBoard (Board board) {
		if (board == null)
			board = new Board ();
		var rows = data.split ("/");
		PieceOnBoard[] redOnBoards = board.redOnBoards;
		PieceOnBoard[] blackOnBoards = board.blackOnBoards;
		int rcnt = 0, bcnt = 0;
		for (int y = 0; y < Board.HEIGHT; y++) {
			int x = 0;
			for (char c : rows[y].toCharArray()) {
				if (Character.isDigit(c)) {
					x += Integer.parseInt(c + "");
				} else if (Character.isLetter(c)) {
					PieceOnSide pos = decodePiece (c);
					if (pos != null) {
						board.getBoard()[x][y] = new PieceOnBoard (
							board, pos.T, pos.getSide(), x, y
						);
						if (pos.getSide() == Side.RED) {
							redOnBoards[rcnt++] = board.getBoard()[x][y];
						} else {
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

	public static boolean isValid (String data) {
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
			if (x != Board.WIDTH) return false;
		}
		for (char c = 'a'; c <= 'z'; c++) {
			PieceOnSide pos = decodePiece (c);
			if (pos == null) continue;
			int cps = pos.T.COUNT_PER_SIDE;
			if (count[Character.isUpperCase (c) ? c - 'A' + 26 : c - 'a'] > cps)
				return false;
		}
		if (args.length != 5) return false;
		if (args[1].length() != 1 || !("wbr".contains (args[1])))
			return false;
		return true;
	}

	public static PieceOnSide decodePiece (char c) {
		// rnbakcp 车马象士将炮兵
		return new PieceOnSide (
			switch (Character.toLowerCase(c)) {
				case 'r' -> Chariot.$;
				case 'n' -> Horse.$;
				case 'b' -> Elephant.$;
				case 'a' -> Advisor.$;
				case 'k' -> General.$;
				case 'c' -> Cannon.$;
				case 'p' -> Soldier.$;
				default -> null;
		}, Character.isUpperCase(c) ? Side.RED : Side.BLACK);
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
}
