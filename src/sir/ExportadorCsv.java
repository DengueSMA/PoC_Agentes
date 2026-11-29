package sir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.StringJoiner;

public class ExportadorCsv implements OuvinteSimulacao {
    private final Path pasta;
    private final Path serie;
    private final Path log;

    public ExportadorCsv(Path pasta) {
        this.pasta = pasta;
        this.serie = pasta.resolve("serie.csv");
        this.log = pasta.resolve("execucao.log");
        try {
            Files.createDirectories(pasta);
            Files.writeString(log, ""); // um registro novo a cada execução do programa
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void passoConcluido(Instantaneo inst) {
        String linha = inst.t() + "," + inst.totalS() + "," + inst.totalI() + "," + inst.totalR() + ","
                + inst.celulasInfectadas() + "," + inst.mensagens() + "," + inst.duracaoMs() + ","
                + inst.recuperacoes() + "\n";
        try {
            if (inst.t() == 0) {
                Files.writeString(serie, "t,S,I,R,celulas_infectadas,mensagens,ms,recuperacoes\n");
            }
            Files.writeString(serie, linha, StandardOpenOption.APPEND);
            if (inst.t() % 5 == 0) {
                Files.writeString(pasta.resolve(String.format("grade_i_t%02d.csv", inst.t())), grade(inst.i()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void registro(Nivel nivel, String texto) {
        String linha = LocalDateTime.now().truncatedTo(ChronoUnit.MILLIS) + " " + nivel + " " + texto + "\n";
        try {
            Files.writeString(log, linha, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String grade(double[][] valores) {
        StringBuilder csv = new StringBuilder();
        for (double[] linha : valores) {
            StringJoiner colunas = new StringJoiner(",");
            for (double valor : linha) {
                colunas.add(Double.toString(valor));
            }
            csv.append(colunas).append('\n');
        }
        return csv.toString();
    }
}
