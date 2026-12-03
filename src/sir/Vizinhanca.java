package sir;

public enum Vizinhanca {
    NO(-1, -1), N(-1, 0), NE(-1, 1),
    O(0, -1), L(0, 1),
    SO(1, -1), S(1, 0), SE(1, 1);

    public final int dx;
    public final int dy;

    Vizinhanca(int dx, int dy) {
        this.dx = dx;
        this.dy = dy;
    }

    public static boolean dentro(int x, int y, int lado) {
        return x >= 0 && y >= 0 && x < lado && y < lado;
    }
}
