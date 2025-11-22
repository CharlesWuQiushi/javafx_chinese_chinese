package core;

import java.util.ArrayList;
import java.util.Objects;

public abstract class Piece {
    protected static char symbolRed, symbolBlack;

    public abstract ArrayList<Location> legalDests (PieceOnBoard pob);
    public static char toSymbol (Side side) {
        return side == Side.BLACK ? symbolBlack : symbolRed;
    }
}
