package core;

public class PieceOnSide {
	protected Piece T;
	protected Side side;

	public PieceOnSide(Piece T, Side side) {
		this.T = T;
		this.side = side;
	}
	public char toSymbol() {
		return T.toSymbol(this.side);
	}
	public char toSymbol(boolean isChn) {
		return T.toSymbol(this.side, isChn);
	}
	public Piece getPieceT() {
		return this.T;
	}
	public String getPieceTypeName() {
		return this.T.getClass().getSimpleName();
	}
	public Side getSide() {
		return this.side;
	}
}
