package core;

public class Move {

	public final PieceOnSide piece, captured;
	public final Location from, to;

	public Move (PieceOnSide piece, Location from, Location to, PieceOnSide captured) {
		this.piece = piece;
		this.from = from;
		this.to = to;
		this.captured = captured;
	}
	public Move (PieceOnBoard pob, Location to) {
		this.piece = pob;
		this.from = pob.getLocation();
		this.to = to;
		this.captured = pob.board.at (to);
	}
}
