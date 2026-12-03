import jade.core.Agent;
import jade.core.AID;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.lang.acl.ACLMessage;
import jade.wrapper.AgentContainer;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Mede o custo de N agentes JADE triviais: criação, memória, threads e uma rodada de mensagens. */
public class BenchAgentesJade {
    static int n;
    static final CountDownLatch fim = new CountDownLatch(1);
    static volatile long tRodadaMs = -1;

    /** Agente que só devolve a mensagem recebida. */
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

    /** Envia um pedido a cada eco e espera todas as respostas, como o passo do coordenador. */
    public static class Coord extends Agent {
        int recebidas = 0;
        long t0;
        protected void setup() {
            addBehaviour(new OneShotBehaviour(this) {
                public void action() {
                    t0 = System.nanoTime();
                    for (int i = 0; i < n; i++) {
                        ACLMessage m = new ACLMessage(ACLMessage.REQUEST);
                        m.addReceiver(new AID("e" + i, AID.ISLOCALNAME));
                        m.setContent("passo");
                        myAgent.send(m);
                    }
                }
            });
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    if (++recebidas == n) {
                        tRodadaMs = (System.nanoTime() - t0) / 1_000_000;
                        fim.countDown();
                    }
                }
            });
        }
    }

    static long rssMb() throws Exception {
        for (String l : Files.readAllLines(Paths.get("/proc/self/status")))
            if (l.startsWith("VmRSS:")) return Long.parseLong(l.replaceAll("\\D", "")) / 1024;
        return -1;
    }

    public static void main(String[] args) throws Exception {
        n = Integer.parseInt(args[0]);
        Runtime rt = Runtime.instance();
        Profile p = new ProfileImpl();
        p.setParameter(Profile.GUI, "false");
        AgentContainer c = rt.createMainContainer(p);
        long t0 = System.nanoTime();
        try {
            for (int i = 0; i < n; i++) c.createNewAgent("e" + i, Eco.class.getName(), null).start();
        } catch (Throwable e) {
            System.out.println("RESULT n=" + n + " FALHOU_NA_CRIACAO " + e);
            System.exit(2);
        }
        long tCria = (System.nanoTime() - t0) / 1_000_000;
        System.gc();
        Thread.sleep(1000);
        long heap = (java.lang.Runtime.getRuntime().totalMemory() - java.lang.Runtime.getRuntime().freeMemory()) >> 20;
        int threads = ManagementFactory.getThreadMXBean().getThreadCount();
        long rss = rssMb();
        c.createNewAgent("coord", Coord.class.getName(), null).start();
        boolean ok = fim.await(180, TimeUnit.SECONDS);
        System.out.printf("RESULT n=%d criacao_ms=%d threads=%d heap_mb=%d rss_mb=%d rodada_ms=%s%n",
                n, tCria, threads, heap, rss, ok ? String.valueOf(tRodadaMs) : "TIMEOUT");
        System.exit(0);
    }
}
