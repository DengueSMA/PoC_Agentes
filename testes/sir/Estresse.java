package sir;

import jade.wrapper.AgentController;
import jade.wrapper.ContainerController;

import java.util.List;
import java.util.Random;

/**
 * Manda 80 comandos aleatórios (Iniciar/Pausar e Recomeçar) e encerra o programa no meio de um passo.
 * Uso: Estresse <intervalo em ms> <semente> <espera inicial em ms>
 */
public class Estresse {
    public static void main(String[] a) throws Exception {
        Parametros p = Parametros.deArgumentos(new String[]{"lado=50", "passos=60", "intervalo=" + a[0], "janela=true"});
        ContainerController c = Plataforma.criarContainerPrincipal();
        OuvinteSimulacao o = new OuvinteSimulacao() {
            public void passoConcluido(Instantaneo i) {
            }

            public void simulacaoConcluida() {
                System.out.println("fim");
            }
        };
        AgentController ag = c.createNewAgent("coordenador", CoordenadorAgent.class.getName(), new Object[]{p, List.of(o)});
        ag.start();
        Thread.sleep(Long.parseLong(a[2]));
        Random r = new Random(Long.parseLong(a[1]));
        for (int k = 0; k < 80; k++) {
            Thread.sleep(r.nextInt(400));
            String cmd = r.nextInt(3) == 0 ? CoordenadorAgent.COMANDO_RECOMECAR : CoordenadorAgent.COMANDO_ALTERNAR;
            ag.putO2AObject(cmd, AgentController.ASYNC);
        }
        System.out.println("ESTRESSE FIM");
        System.exit(0);
    }
}
