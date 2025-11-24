package core;

import java.util.ArrayList;
import java.util.Objects;

public abstract class Piece {
    public int x;
    public int y;
    protected Side side;
    public boolean alive;

    Piece (Side side, Location location) {
        this.x = location.x;
        this.y = location.y;
        this.side = side;
        this.alive = true;
    }
    Piece (Side side, int x, int y) {
        this.x = x;
        this.y = y;
        this.side = side;
        this.alive = true;
    }

    public boolean isAlive() {
        return alive;
    }
    public Location getLocation() {
        return new Location(x, y);
    }
    public Side getSide() {
        return side;
    }

    public abstract ArrayList<Location> legalDests (Board board);
    public abstract char toSymbol ();

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Piece piece = (Piece) o;
        return x == piece.x && y == piece.y && side == piece.side && alive == piece.alive;
    }

    @Override
    public int hashCode() {
        return Objects.hash(x, y, side, alive);
    }
}
