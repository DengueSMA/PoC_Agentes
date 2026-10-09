package sir;

/** Autômato SIR de White, Martín del Rey e Sánchez (2007): Modelo1.md, eq. (2)-(4). */
public final class Regra {
    private Regra() {
    }

    public static double[] aplicar(double s, double i, double r, double exposicao) {
        double novosLocais = Parametros.VIRULENCIA * s * i;
        double novosVizinhos = s * exposicao;
        return new double[]{
                s - novosLocais - novosVizinhos,
                (1 - Parametros.RECUPERACAO) * i + novosLocais + novosVizinhos,
                r + Parametros.RECUPERACAO * i
        };
    }

    public static boolean valido(double s, double i, double r) {
        return s >= 0 && i >= 0 && r >= 0 && s <= 1 && i <= 1 && r <= 1;
    }
}
