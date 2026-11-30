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
            String chave = chaveValor[0], valor = chaveValor[1];
            switch (chave) {
                case "lado" -> lado = (int) inteiro(chave, valor, 1);
                case "passos" -> passos = (int) inteiro(chave, valor, 0);
                case "intervalo" -> intervaloMs = inteiro(chave, valor, 0);
                case "janela" -> janela = simOuNao(chave, valor);
                case "sniffer" -> sniffer = simOuNao(chave, valor);
                case "limite" -> limiteMs = inteiro(chave, valor, 1);
                case "rma" -> rma = simOuNao(chave, valor);
                default -> throw new IllegalArgumentException("Parâmetro desconhecido: " + chave);
            }
        }
        return new Parametros(lado, passos, intervaloMs, janela, sniffer, limiteMs, rma);
    }

    // Sem esta checagem, lado negativo derrubaria o coordenador e deixaria o processo pendurado.
    private static long inteiro(String chave, String valor, long minimo) {
        long numero;
        try {
            numero = Long.parseLong(valor.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(chave + " deve ser um número inteiro: " + valor);
        }
        if (numero < minimo || numero > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(chave + " deve estar entre " + minimo + " e " + Integer.MAX_VALUE
                    + ": " + valor);
        }
        return numero;
    }

    private static boolean simOuNao(String chave, String valor) {
        return switch (valor.trim().toLowerCase()) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(chave + " deve ser true ou false: " + valor);
        };
    }
}
