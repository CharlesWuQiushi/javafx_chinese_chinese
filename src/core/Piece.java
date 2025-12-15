package core;

import java.util.ArrayList;
import java.util.Objects;

public sealed abstract class Piece
    permits General, Advisor, Elephant, Horse, Chariot, Cannon, Soldier {
    protected char symbolRed, symbolBlack, engSymbolRed, engSymbolBlack;
    public static final int TOTAL_TYPE_COUNT = 7;
    public final int COUNT_PER_SIDE;
    public final boolean IS_LINEAR;

    protected abstract ArrayList<Location> legalDests (PieceOnBoard pob);
    protected char toSymbol (Side side) {
        return toSymbol(side, true);
    }
    protected char toSymbol (Side side, boolean isChn) {
        return side == Side.BLACK
            ? (isChn ? symbolBlack : engSymbolBlack)
            : (isChn ? symbolRed : engSymbolRed);
    }
    Piece (char symbolBlack, char symbolRed, char engSymbolBlack, char engSymbolRed, int countPerSide, boolean isLinear) {
        this.symbolBlack = symbolBlack;
        this.symbolRed = symbolRed;
        this.engSymbolBlack = engSymbolBlack;
        this.engSymbolRed = engSymbolRed;
        this.COUNT_PER_SIDE = countPerSide;
        this.IS_LINEAR = isLinear;
    }
}
