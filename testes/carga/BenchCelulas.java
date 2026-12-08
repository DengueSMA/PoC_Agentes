import jade.core.AID;
import jade.core.Agent;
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
import java.util.SplittableRandom;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Opção (b): células são agentes JADE; pessoas e mosquitos são agentes leves (objetos com estado e regra própria)
 * executados pela célula. Simula DIAS dias com um coordenador síncrono e mede tempo e memória.
 * Uso: CELULAS PESSOAS MOSQ_POR_PESSOA DIAS
 * As regras são só para medir custo (não são o modelo da dengue).
 */
public class BenchCelulas {
    static int nCel, pessoas, dias;
    static double mosqPorPessoa;
    static final CountDownLatch fim = new CountDownLatch(1);

    static final class Pessoa {
        byte estado; // 0 S, 1 E, 2 I, 3 R
        short dias;
        int casa, trabalho;
        void agir(double pPicadaInfectante, SplittableRandom r) {
            dias++;
            if (estado == 0 && r.nextDouble() < pPicadaInfectante) { estado = 1; dias = 0; }
            else if (estado == 1 && dias >= 5) { estado = 2; dias = 0; }
            else if (estado == 2 && dias >= 7) { estado = 3; dias = 0; }
        }
    }

    static final class Mosquito {
        byte estado; // 0 S, 1 E, 2 I, 3 morto
        short dias;
        void agir(double pPicarInfectado, SplittableRandom r) {
            dias++;
            if (r.nextDouble() < 0.1) { estado = 0; dias = 0; return; } // morre e é reposto
            if (estado == 0 && r.nextDouble() < pPicarInfectado) { estado = 1; dias = 0; }
            else if (estado == 1 && dias >= 10) { estado = 2; dias = 0; }
        }
    }

    public static class Celula extends Agent {
        Pessoa[] ps;
        Mosquito[] ms;
        int idx, infectadosVizinhas, avisos;
        final SplittableRandom r = new SplittableRandom();
        protected void setup() {
            idx = (Integer) getArguments()[0];
            int np = pessoas / nCel + (idx < pessoas % nCel ? 1 : 0);
            ps = new Pessoa[np];
            for (int i = 0; i < np; i++) {
                ps[i] = new Pessoa();
                ps[i].casa = idx;
                ps[i].trabalho = r.nextInt(nCel);
                if (r.nextDouble() < 0.001) ps[i].estado = 2;
            }
            int nm = (int) Math.round(np * mosqPorPessoa);
            ms = new Mosquito[nm];
            for (int i = 0; i < nm; i++) ms[i] = new Mosquito();
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    if (m.getPerformative() == ACLMessage.REQUEST) passo(m);
                    else infectadosVizinhas += Integer.parseInt(m.getContent());
                }
            });
        }
        void passo(ACLMessage pedido) {
            int infP = 0, infM = 0;
            for (Pessoa p : ps) if (p.estado == 2) infP++;
            for (Mosquito q : ms) if (q.estado == 2) infM++;
            double fracMI = ms.length == 0 ? 0.0005 * (infP + infectadosVizinhas / 8.0) : (double) infM / ms.length;
            double fracPI = ps.length == 0 ? 0 : (infP + infectadosVizinhas / 8.0) / ps.length;
            for (Pessoa p : ps) p.agir(0.3 * fracMI, r);
            for (Mosquito q : ms) q.agir(0.3 * fracPI, r);
            infectadosVizinhas = 0;
            // avisa 8 "vizinhas" (índices próximos), como na vizinhança da grade
            for (int d = 1; d <= 8; d++) {
                ACLMessage inf = new ACLMessage(ACLMessage.INFORM);
                inf.addReceiver(new AID("c" + ((idx + d) % nCel), AID.ISLOCALNAME));
                inf.setContent(String.valueOf(infP));
                send(inf);
            }
            ACLMessage resp = pedido.createReply();
            resp.setPerformative(ACLMessage.INFORM);
            resp.setContent("pronto");
            send(resp);
        }
    }

    public static class Coord extends Agent {
        int prontos, dia;
        long t0, tDia;
        void anunciar() {
            prontos = 0;
            tDia = System.nanoTime();
            for (int i = 0; i < nCel; i++) {
                ACLMessage m = new ACLMessage(ACLMessage.REQUEST);
                m.addReceiver(new AID("c" + i, AID.ISLOCALNAME));
                m.setConversationId("passo");
                send(m);
            }
        }
        protected void setup() {
            addBehaviour(new OneShotBehaviour(this) { public void action() { t0 = System.nanoTime(); anunciar(); } });
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    if (++prontos == nCel) {
                        if (++dia < dias) anunciar();
                        else fim.countDown();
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

    public static void main(String[] a) throws Exception {
        nCel = Integer.parseInt(a[0]);
        pessoas = Integer.parseInt(a[1]);
        mosqPorPessoa = Double.parseDouble(a[2]);
        dias = Integer.parseInt(a[3]);
        Runtime rt = Runtime.instance();
        Profile p = new ProfileImpl();
        p.setParameter(Profile.GUI, "false");
        p.setParameter(Profile.LOCAL_PORT, "1399");
        AgentContainer c = rt.createMainContainer(p);
        long t0 = System.nanoTime();
        for (int i = 0; i < nCel; i++) c.createNewAgent("c" + i, Celula.class.getName(), new Object[]{i}).start();
        Thread.sleep(500);
        long tCria = (System.nanoTime() - t0) / 1_000_000;
        long tIni = System.nanoTime();
        c.createNewAgent("coord", Coord.class.getName(), null).start();
        boolean ok = fim.await(1800, TimeUnit.SECONDS);
        long tTotal = (System.nanoTime() - tIni) / 1_000_000;
        System.gc();
        long heap = (java.lang.Runtime.getRuntime().totalMemory() - java.lang.Runtime.getRuntime().freeMemory()) >> 20;
        System.out.printf("RESULT celulas=%d pessoas=%d mosq_por_pessoa=%.1f mosquitos=%d dias=%d ok=%s criacao_ms=%d "
                        + "total_ms=%d ms_por_dia=%.1f threads=%d heap_mb=%d rss_mb=%d%n",
                nCel, pessoas, mosqPorPessoa, Math.round(pessoas * mosqPorPessoa), dias, ok, tCria, tTotal,
                (double) tTotal / dias, ManagementFactory.getThreadMXBean().getThreadCount(), heap, rssMb());
        System.exit(0);
    }
}
