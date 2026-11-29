package sir;

/**
 * @param limiteMs tempo máximo que uma conversa (passo, reinício ou restauração) pode esperar pelas
 *                 respostas das células antes de o coordenador considerar que houve falha e recuperar
 */
public record Parametros(int lado, int passos, long intervaloMs, boolean janela, boolean sniffer, long limiteMs,
                         boolean rma) {
    public static final double VIRULENCIA = 0.3;
    public static final double RECUPERACAO = 0.2;
    public static final double CONECTIVIDADE = 1.0;
    public static final double MOBILIDADE = 0.5;
    public static final double MU = CONECTIVIDADE * MOBILIDADE * VIRULENCIA;

    public static final double[] ESTADO_CENTRO = {0.7, 0.3, 0.0};

    public int centro() {
        return lado / 2;
    }

    public static Parametros deArgumentos(String[] args) {
        int lado = 50;
        int passos = 60;
        long intervaloMs = 150;
        boolean janela = true;
        boolean sniffer = false;
        long limiteMs = 10_000;
        boolean rma = false;
        for (String arg : args) {
            String[] chaveValor = arg.split("=", 2);
            if (chaveValor.length != 2) {
                throw new IllegalArgumentException("Argumento deve ser chave=valor: " + arg);
            }
            switch (chaveValor[0]) {
                case "lado" -> lado = Integer.parseInt(chaveValor[1]);
                case "passos" -> passos = Integer.parseInt(chaveValor[1]);
                case "intervalo" -> intervaloMs = Long.parseLong(chaveValor[1]);
                case "janela" -> janela = Boolean.parseBoolean(chaveValor[1]);
                case "sniffer" -> sniffer = Boolean.parseBoolean(chaveValor[1]);
                case "limite" -> limiteMs = Long.parseLong(chaveValor[1]);
                case "rma" -> rma = Boolean.parseBoolean(chaveValor[1]);
                default -> throw new IllegalArgumentException("Parâmetro desconhecido: " + chaveValor[0]);
            }
        }
        return new Parametros(lado, passos, intervaloMs, janela, sniffer, limiteMs, rma);
    }
}
