package sir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.StringJoiner;

public class ExportadorCsv implements OuvinteSimulacao {
    private final Path pasta;
    private final Path serie;

    public ExportadorCsv(Path pasta) {
        this.pasta = pasta;
        this.serie = pasta.resolve("serie.csv");
        try {
            Files.createDirectories(pasta);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public void passoConcluido(Instantaneo inst) {
        String linha = inst.t() + "," + inst.totalS() + "," + inst.totalI() + "," + inst.totalR() + ","
                + inst.celulasInfectadas() + "," + inst.mensagens() + "," + inst.duracaoMs() + "\n";
        try {
            if (inst.t() == 0) {
                Files.writeString(serie, "t,S,I,R,celulas_infectadas,mensagens,ms\n");
            }
            Files.writeString(serie, linha, StandardOpenOption.APPEND);
            if (inst.t() % 5 == 0) {
                Files.writeString(pasta.resolve(String.format("grade_i_t%02d.csv", inst.t())), grade(inst.i()));
            }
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
