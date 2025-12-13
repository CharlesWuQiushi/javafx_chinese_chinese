package core;

import static server.JsonHelpers.*;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class MoveOnBoardNotated extends MoveOnBoard {
	public final String notationChn, notationEng;

	public MoveOnBoardNotated (PieceOnBoard pob, Location to) {
		super (pob, to);
		this.notationChn = generateNotation(pob, to, true);
		this.notationEng = generateNotation(pob, to, false);
	}

	public String getNotationChn() {
		return notationChn;
	}

	public String getNotationEng() {
		return notationEng;
	}

	public static String generateNotation (PieceOnBoard pob, Location to, boolean isChn) {
		String pName = pieceName (pob, isChn);
		char aName = actionName (pob, to, isChn);
		char dName = destinationName(pob, to, aName, isChn);
		return pName + aName + dName;
	}

	private static char destinationName(PieceOnBoard pob, Location to, char action, boolean isChn) {
		LocationOnSide toOnSide = new LocationOnSide(pob.side, to);
		char pingAction = isChn ? '平' : '=';
		if (action == pingAction || (!pob.T.IS_LINEAR)) {
			return isChn 
				? toOnSide.chineseFileChar() 
				: toOnSide.arabicFileChar();
		} else {
			int steps = Math.abs(to.y - pob.y);
			return isChn 
				? LocationOnSide.chineseNumberChar(steps)
				: (char) ('0' + steps);
		}
	}

	private static String pieceName (PieceOnBoard pob, boolean isChn) {
		if (pob == null) return "？？";
		char symbol = pob.toSymbol(isChn);
		LocationOnSide locOnSide = new LocationOnSide(pob);

		if (pob.getPieceT() == Soldier.$) {
			return soldierPieceName(pob, isChn);
		} else {
			int foulCount = pob.getNumberOfFoulOnFile(),
				foulIndex = pob.getPositionIndexOnFile();
			if (foulCount > 1) {
				return isChn
					? String.format("%c%c", foulIndex == 1 ? '前' : '后', symbol)
					: String.format("%c%c", symbol, foulIndex == 1 ? '-' : '+');
			} else {
				return String.format("%c%c", symbol,
					isChn ? locOnSide.chineseFileChar() : locOnSide.arabicFileChar());
			}
		}
	}

	private static String soldierPieceName(PieceOnBoard pob, boolean isChn) {
		Board board = pob.board;
		char symbol = pob.toSymbol(isChn);

		int[] soldierCountByFile = new int[Board.WIDTH];
		var pobOnSide = board.getSidePiecesArray(pob.side);
		for (PieceOnBoard p : pobOnSide)
			if (p != null && p.T == Soldier.$ && p.isAlive())
				soldierCountByFile[p.x]++;
		int multiSoldierFiles = 0;
		for (int cnt : soldierCountByFile)
			if (cnt >= 2) multiSoldierFiles++;

		int countOnFile = soldierCountByFile[pob.x];
		int indexOnFile = 0;
		for (PieceOnBoard p : pobOnSide) {
			if (p != null && p.T == Soldier.$ && p.isAlive() && p.x == pob.x) {
				if (p.y <= pob.y) indexOnFile++;
			}
		}
		if (pob.side == Side.RED)
			indexOnFile = countOnFile - indexOnFile + 1;

		LocationOnSide locOnSide = new LocationOnSide(pob);
		if (countOnFile == 1) {
			return String.format("%c%c", symbol,
				isChn ? locOnSide.chineseFileChar() : locOnSide.arabicFileChar());
		}

		String posName = getSoldierPositionName(countOnFile, indexOnFile, isChn);
		if (isChn) {
			return posName + (
				multiSoldierFiles >= 2 ? locOnSide.chineseFileChar() : symbol
			);
		} else {
			if (countOnFile == 2) {
				return symbol + posName;
			} else {
				return posName + locOnSide.arabicFileChar();
			}
		}
	}

	private static String getSoldierPositionName(int countOnFile, int indexOnFile, boolean isChn) {
		if (isChn) {
			if (countOnFile == 2) {
				return indexOnFile == 1 ? "前" : "后";
			} else if (countOnFile == 3) {
				return switch (indexOnFile) {
					case 1 -> "前";
					case 2 -> "中";
					case 3 -> "后";
					default -> "？";
				};
			} else {
				return switch (indexOnFile) {
					case 1 -> "前";
					case 2 -> "二";
					case 3 -> "三";
					case 4 -> "四";
					case 5 -> "五";
					default -> "？";
				};
			}
		} else {
			if (countOnFile == 2) {
				return indexOnFile == 1 ? "+" : "-";
			} else {
				return String.valueOf(indexOnFile);
			}
		}
	}

	public static char actionName (PieceOnBoard pob, Location to, boolean isChn) {
		if (pob == null || to == null) return isChn ? '？' : '?';
		LocationOnSide frOnSide = new LocationOnSide(pob),
			toOnSide = new LocationOnSide(pob.side, to);
		return switch (Integer.signum(toOnSide.getRank() - frOnSide.getRank())) {
			case 0 -> isChn ? '平' : '=';
			case 1 -> isChn ? '进' : '+';
			case -1 -> isChn ? '退' : '-';
			default -> isChn ? '？' : '?';
		};
	}

	@Override
	public String toString () {
		return toString (true);
	}
	public String toString (boolean isChn) {
		return isChn ? notationChn : notationEng;
	}

	public ObjectNode toJsonNode () {
		var node = mapper.createObjectNode ();
		node.put ("piece_type", this.piece.getPieceTypeName());
		node.put ("from_x", from.x);
		node.put ("from_y", from.y);
		node.put ("to_x", to.x);
		node.put ("to_y", to.y);
		node.put ("notation_chn", notationChn);
		node.put ("notation_eng", notationEng);
		node.put ("verdict", verdict.name());
		return node;
	}
}
