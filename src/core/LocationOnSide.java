package core;

public class LocationOnSide extends Location {
	protected Side side;
	LocationOnSide(Side side, int x, int y) {
		super (x, y);
		this.side = side;
	}
	LocationOnSide (PieceOnBoard pob) {
		super (pob.x, pob.y);
		this.side = pob.side;
	}
	LocationOnSide (Side side, Location loc) {
		this (side, loc.x, loc.y);
	}
	public Side getSide() {
		return side;
	}
	public void setSide(Side side) {
		this.side = side;
	}
	public int getFile () {
		return (side == Side.RED) ? (x + 1) : (9 - x);
	}
	public static int getFile (Side side, int x) {
		return (side == Side.RED) ? (x + 1) : (9 - x);
	}
	public int getRank () {
		return (side == Side.RED) ? (10 - y) : (y + 1);
	}
	public static int getRank (Side side, int y) {
		return (side == Side.RED) ? (10 - y) : (y + 1);
	}

	public char chineseFileChar() {
		return side == Side.RED
			? chineseNumberChar(getFile())
			: Integer.toString(getFile()).charAt(0);
	}
	public static char chineseFileChar (Side side, int x) {
		return side == Side.RED
			? chineseNumberChar(getFile(side, x))
			: Integer.toString(getFile(side, x)).charAt(0);
	}
	public char arabicFileChar() {
		return (char) ('0' + getFile());
	}
	public static char englishFileChar (Side side, int x) {
		return (char) ('0' + getFile(side, x));
	}

	public static char chineseNumberChar(int n) {
		String cn = "零一二三四五六七八九十";
		if (n >= 0 && n < 10)
			return cn.charAt(n);
		return '？';
	}
}