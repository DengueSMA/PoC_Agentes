package sir;

import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Main {
    public static void main(String[] args) throws Exception {
        Parametros parametros = Parametros.deArgumentos(args);

        Profile perfil = new ProfileImpl();
        perfil.setParameter(Profile.LOCAL_HOST, "127.0.0.1");
        perfil.setParameter(Profile.NO_MTP, "true");
        ContainerController container = Runtime.instance().createMainContainer(perfil);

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
