package sir;

import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.OneShotBehaviour;
import jade.lang.acl.ACLMessage;
import jade.wrapper.ContainerController;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Um agente intruso manda mensagens malformadas, com a ontologia do modelo, para algumas células no meio da
 * simulação. Elas têm de ser descartadas com aviso, sem derrubar a célula, e a simulação tem de concluir.
 */
public class TesteMensagemInvalida {
    public static class Intruso extends Agent {
        @Override
        protected void setup() {
            addBehaviour(new OneShotBehaviour() {
                @Override
                public void action() {
                    enviar(ACLMessage.INFORM, "lixo", "celula-25-25");             // exposição sem campos
                    enviar(ACLMessage.INFORM, "x;nao-numero", "celula-25-24");     // exposição com número inválido
                    enviar(ACLMessage.REQUEST, "a;b", "celula-24-24");             // pedido de passo inválido
                    enviar(ACLMessage.REQUEST, "1;2", "celula-24-25");             // pedido sem o 3º campo
                    System.out.println("TESTE: intruso enviou 4 mensagens malformadas");
                }
            });
        }

        private void enviar(int performativa, String conteudo, String celula) {
            ACLMessage msg = new ACLMessage(performativa);
            msg.setOntology(Mensagens.ONTOLOGIA);
            msg.setConversationId("intruso");
            msg.setContent(conteudo);
            msg.addReceiver(new AID(celula, AID.ISLOCALNAME));
            send(msg);
        }
    }

    public static void main(String[] a) throws Exception {
        Parametros p = Parametros.deArgumentos(new String[]{"lado=50", "passos=35", "intervalo=0", "janela=false"});
        ContainerController c = Plataforma.criarContainerPrincipal();
        AtomicInteger ultimo = new AtomicInteger();
        CountDownLatch fim = new CountDownLatch(1);
        OuvinteSimulacao o = new OuvinteSimulacao() {
            public void passoConcluido(Instantaneo i) { ultimo.set(i.t()); }
            public void simulacaoConcluida() { fim.countDown(); }
        };
        c.createNewAgent("coordenador", CoordenadorAgent.class.getName(),
                new Object[]{p, List.of(new ExportadorCsv(Path.of("saida")), o)}).start();
        while (ultimo.get() < 3) Thread.sleep(2);
        c.createNewAgent("intruso", Intruso.class.getName(), null).start();
        boolean ok = fim.await(120, TimeUnit.SECONDS);
        System.out.println("TESTE: concluiu = " + ok + ", t final = " + ultimo.get());
        System.exit(ok ? 0 : 2);
    }
}
