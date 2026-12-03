package sir;

import jade.core.AID;

public final class Mensagens {
    public static final String ONTOLOGIA = "dengue-sir";
    public static final String CONVERSA_PASSO = "passo-";
    public static final String CONVERSA_REINICIAR = "reiniciar-";
    public static final String CONVERSA_RECUPERAR = "recuperar-";
    public static final String PREFIXO_CELULA = "celula-";

    private Mensagens() {
    }

    public static String nomeCelula(int x, int y) {
        return PREFIXO_CELULA + x + "-" + y;
    }

    public static boolean ehCelula(AID aid) {
        return aid != null && aid.getLocalName().startsWith(PREFIXO_CELULA);
    }

    /** Pedido que impõe um estado à célula: o Recomeçar ou a restauração de uma recuperação. */
    public static boolean ehReinicio(String conversa) {
        return conversa != null
                && (conversa.startsWith(CONVERSA_REINICIAR) || conversa.startsWith(CONVERSA_RECUPERAR));
    }

    public static AID aidCelula(int x, int y) {
        return new AID(nomeCelula(x, y), AID.ISLOCALNAME);
    }

    public static String passo(int t, boolean propagar, int esperadas) {
        return t + ";" + propagar + ";" + esperadas;
    }

    public static String reiniciar(double s, double i, double r) {
        return s + ";" + i + ";" + r;
    }

    public static String exposicao(int t, double i) {
        return t + ";" + i;
    }

    public static String estado(int t, double s, double i, double r) {
        return t + ";" + s + ";" + i + ";" + r;
    }

    public static String[] campos(String conteudo) {
        return conteudo.split(";");
    }

    /** Trecho curto do conteúdo, para registrar uma mensagem descartada sem despejar texto grande no log. */
    public static String resumo(String conteudo) {
        if (conteudo == null) {
            return "(vazio)";
        }
        return conteudo.length() <= 80 ? conteudo : conteudo.substring(0, 77) + "...";
    }
}
