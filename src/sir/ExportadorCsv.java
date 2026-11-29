package sir;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.StringJoiner;

/**
 * Grava cada execução numa pasta própria, saida/AAAA-MM-DD_HH-MM-SS/ (serie.csv, grade_i_tNN.csv e
 * execucao.log). Uma execução começa quando o programa abre e a cada Recomeçar. O nome da pasta
 * mais recente fica em saida/ultima.txt.
 */
public class ExportadorCsv implements OuvinteSimulacao {
    private static final DateTimeFormatter NOME_DA_PASTA = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    private final Path base;
    private Path pasta;
    private Path serie;
    private Path log;
    private boolean emUso; // a pasta atual já recebeu o t = 0 de uma execução

    public ExportadorCsv(Path base) {
        this.base = base;
        abrirExecucao();
    }

    /** Pasta da execução atual. */
    public synchronized Path pasta() {
        return pasta;
    }

    private void abrirExecucao() {
        try {
            Files.createDirectories(base);
            String nome = LocalDateTime.now().format(NOME_DA_PASTA);
            Path candidata = base.resolve(nome);
            for (int n = 2; Files.exists(candidata); n++) { // duas execuções no mesmo segundo
                candidata = base.resolve(nome + "_" + n);
            }
            Files.createDirectory(candidata);
            pasta = candidata;
            serie = pasta.resolve("serie.csv");
            log = pasta.resolve("execucao.log");
            Files.writeString(log, "");
            Files.writeString(base.resolve("ultima.txt"), pasta.getFileName() + System.lineSeparator());
            emUso = false;
            System.out.println("Saída desta execução: " + pasta);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    public synchronized void passoConcluido(Instantaneo inst) {
        String linha = inst.t() + "," + inst.totalS() + "," + inst.totalI() + "," + inst.totalR() + ","
                + inst.celulasInfectadas() + "," + inst.mensagens() + "," + inst.duracaoMs() + ","
                + inst.recuperacoes() + "\n";
        try {
            if (inst.t() == 0) {
                if (emUso) {
                    abrirExecucao(); // Recomeçar: a nova execução vai para outra pasta
                }
                emUso = true;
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
