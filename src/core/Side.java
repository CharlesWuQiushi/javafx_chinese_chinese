package core;

public enum Side {
    BLACK, RED;

    public Side opposite() {
        return this == BLACK ? RED : BLACK;
    }
}
