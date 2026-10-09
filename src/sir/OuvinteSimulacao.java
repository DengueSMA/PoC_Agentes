package sir;

public interface OuvinteSimulacao {
    void passoConcluido(Instantaneo instantaneo);

    default void simulacaoConcluida() {
    }
}
