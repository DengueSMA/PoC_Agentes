package sir;

import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Main {
    public static void main(String[] args) throws Exception {
        Parametros parametros;
        try {
            parametros = Parametros.deArgumentos(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Parâmetro inválido: " + e.getMessage());
            System.exit(2);
            return;
        }

        ContainerController container = Plataforma.criarContainerPrincipal();

        List<OuvinteSimulacao> ouvintes = new ArrayList<>();
        ExportadorCsv exportador = new ExportadorCsv(Path.of("saida"));
        ouvintes.add(exportador);
        Janela[] janela = new Janela[1];
        if (parametros.janela()) {
            SwingUtilities.invokeAndWait(() -> {
                janela[0] = new Janela(parametros);
                janela[0].mostrarPastaDeSaida(exportador::pasta);
                janela[0].setVisible(true);
            });
            ouvintes.add(janela[0]);
        } else {
            ouvintes.add(new OuvinteSimulacao() {
                @Override
                public void passoConcluido(Instantaneo instantaneo) {
                }

                @Override
                public void simulacaoConcluida() {
                    System.exit(0);
                }
            });
        }

        // Janela de administração do JADE, para testar a recuperação na mão: botão direito numa
        // célula -> Kill (morte) ou Suspend (travada).
        if (parametros.rma()) {
            container.createNewAgent("rma", "jade.tools.rma.rma", null).start();
        }
        if (parametros.sniffer()) {
            container.createNewAgent("sniffer", "jade.tools.sniffer.Sniffer", null).start();
        }

        AgentController coordenador = container.createNewAgent("coordenador", CoordenadorAgent.class.getName(),
                new Object[]{parametros, List.copyOf(ouvintes)});
        coordenador.start();
        if (janela[0] != null) {
            janela[0].conectar(coordenador);
        }
    }
}
