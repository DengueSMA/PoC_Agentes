import jade.core.AID;
import jade.core.Agent;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.lang.acl.ACLMessage;
import jade.wrapper.AgentContainer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Mede uma rodada "coordenador pede, N agentes respondem" com os agentes no mesmo contêiner (local) ou noutro
 * contêiner, em outro processo Java (remoto).
 * Uso: local N | main PORTA N FLAG | perif PORTA N FLAG
 */
public class BenchContainers {
    static int n;
    static final int RODADAS = 5;
    static final CountDownLatch fim = new CountDownLatch(1);

    public static class Eco extends Agent {
        protected void setup() {
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    ACLMessage r = m.createReply();
                    r.setPerformative(ACLMessage.INFORM);
                    myAgent.send(r);
                }
            });
        }
    }

    public static class Coord extends Agent {
        int recebidas = 0, rodada = 0;
        long t0;
        void enviar() {
            recebidas = 0;
            t0 = System.nanoTime();
            for (int i = 0; i < n; i++) {
                ACLMessage m = new ACLMessage(ACLMessage.REQUEST);
                m.addReceiver(new AID("e" + i, AID.ISLOCALNAME));
                myAgent().send(m);
            }
        }
        Agent myAgent() { return this; }
        protected void setup() {
            addBehaviour(new OneShotBehaviour(this) { public void action() { enviar(); } });
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    if (++recebidas == n) {
                        System.out.printf("RODADA %d n=%d ms=%d%n", ++rodada, n, (System.nanoTime() - t0) / 1_000_000);
                        if (rodada < RODADAS) enviar(); else fim.countDown();
                    }
                }
            });
        }
    }

    static AgentContainer criarEcos(AgentContainer c) throws Exception {
        for (int i = 0; i < n; i++) c.createNewAgent("e" + i, Eco.class.getName(), null).start();
        return c;
    }

    public static void main(String[] a) throws Exception {
        Runtime rt = Runtime.instance();
        String modo = a[0];
        if (modo.equals("local")) {
            n = Integer.parseInt(a[1]);
            Profile p = new ProfileImpl();
            p.setParameter(Profile.GUI, "false");
            p.setParameter(Profile.LOCAL_PORT, "1299");
            AgentContainer c = criarEcos(rt.createMainContainer(p));
            c.createNewAgent("coord", Coord.class.getName(), null).start();
            fim.await(300, TimeUnit.SECONDS);
            System.exit(0);
        }
        String porta = a[1];
        n = Integer.parseInt(a[2]);
        Path flag = Paths.get(a[3]);
        if (modo.equals("main")) {
            Profile p = new ProfileImpl();
            p.setParameter(Profile.GUI, "false");
            p.setParameter(Profile.LOCAL_PORT, porta);
            AgentContainer c = rt.createMainContainer(p);
            while (!Files.exists(flag)) Thread.sleep(200);
            c.createNewAgent("coord", Coord.class.getName(), null).start();
            fim.await(300, TimeUnit.SECONDS);
            System.exit(0);
        } else {
            Profile p = new ProfileImpl();
            p.setParameter(Profile.MAIN_HOST, "localhost");
            p.setParameter(Profile.MAIN_PORT, porta);
            p.setParameter(Profile.LOCAL_PORT, String.valueOf(Integer.parseInt(porta) + 1));
            criarEcos(rt.createAgentContainer(p));
            Files.createFile(flag);
            Thread.sleep(Long.MAX_VALUE);
        }
    }
}
