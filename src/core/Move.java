package core;

public class Move {

	protected Piece piece;
	protected Location dest;
	protected Piece captured;

	public Move(Piece piece, Location dest, Piece captured) {
		this.piece = piece;
		this.dest = dest;
		this.captured = captured;
	}

	public Piece getPiece() {
		return piece;
	}
	public Location getDest() {
		return dest;
	}
	public Piece getCaptured() {
		return captured;
	}

	@Override
	public String toString() {
		return toString(true, null);
	}
	public String toString(boolean isChn) {
		return toString(isChn, null);
	}
	public String toString(boolean isChn, Piece[] onboardPieces) {
		if (piece == null || dest == null) {
			return "";
		}
		Location from = piece.getLocation();
		int fx = from.x, fy = from.y;
		int tx = dest.x, ty = dest.y;
		int dy = ty - fy;
		Side side = piece.getSide();

		int fromFile = fileNumberForSide(side, fx);
		int toFile = fileNumberForSide(side, tx);

		boolean horizontal = (fy == ty);
		boolean vertical = (fx == tx);
		boolean forward = side == Side.RED ? dy < 0 : dy > 0;

		// TODO

		return "";
	}

	private static int fileNumberForSide(Side side, int x) {
		return side == Side.BLACK ? x + 1 : 9 - x;
	}
	private static char chineseFileChar(Side side, int file) {
		return side == Side.RED
			? chineseNumberChar(file)
			: Integer.toString(file).charAt(0);
	}
	private static char chineseNumberChar(int n) {
		String cn = "零一二三四五六七八九十";
		if (n >= 0 && n < 10)
			return cn.charAt(n);
		return '无';
	}
	private static char englishAbbr(Piece p) {
		if (p == null) return '?';
		if (p instanceof General) return 'G';
		if (p instanceof Advisor) return 'A';
		if (p instanceof Elephant) return 'E';
		if (p instanceof Horse) return 'H';
		if (p instanceof Chariot) return 'R';
		if (p instanceof Cannon) return 'C';
		if (p instanceof Soldier) return 'S';
		return p.toSymbol();
	}
}
