package sir;

public record Instantaneo(int t, double[][] s, double[][] i, double[][] r,
                          double totalS, double totalI, double totalR,
                          int celulasInfectadas, long mensagens, long duracaoMs) {
    static Instantaneo de(int t, double[][] s, double[][] i, double[][] r, long mensagens, long duracaoMs) {
        double totalS = 0, totalI = 0, totalR = 0;
        int infectadas = 0;
        for (int x = 0; x < s.length; x++) {
            for (int y = 0; y < s.length; y++) {
                totalS += s[x][y];
                totalI += i[x][y];
                totalR += r[x][y];
                if (i[x][y] > 0) {
                    infectadas++;
                }
            }
        }
        return new Instantaneo(t, copiar(s), copiar(i), copiar(r), totalS, totalI, totalR,
                infectadas, mensagens, duracaoMs);
    }

    private static double[][] copiar(double[][] m) {
        double[][] copia = new double[m.length][];
        for (int x = 0; x < m.length; x++) {
            copia[x] = m[x].clone();
        }
        return copia;
    }

    public int lado() {
        return s.length;
    }
}
