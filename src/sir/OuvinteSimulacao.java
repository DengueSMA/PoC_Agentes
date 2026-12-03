package sir;

public interface OuvinteSimulacao {
    enum Nivel { INFO, RECUPERACAO, ERRO }

    void passoConcluido(Instantaneo instantaneo);

    default void simulacaoConcluida() {
    }

    /** Evento do registro da execução (início, recuperações, falhas, resumo final). */
    default void registro(Nivel nivel, String texto) {
    }
}
