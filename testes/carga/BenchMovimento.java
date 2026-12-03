import jade.core.AID;
import jade.core.Agent;
import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.OneShotBehaviour;
import jade.lang.acl.ACLMessage;
import jade.wrapper.AgentContainer;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Opção (b) com deslocamento diário: de manhã cada pessoa que trabalha fora vai (por mensagem) para a célula de
 * trabalho; à tarde a célula de destino decide quem foi picado ali e devolve a lista; à noite cada célula aplica as
 * regras das suas pessoas e mosquitos. O coordenador conduz as 3 fases do dia.
 * Uso: CELULAS PESSOAS MOSQ_POR_PESSOA DIAS FRACAO_QUE_SAI aleatorio|rede
 */
public class BenchMovimento {
    static int nCel, pessoas, dias;
    static double mosqPorPessoa, fracSai;
    static boolean rede;
    static final CountDownLatch fim = new CountDownLatch(1);
    static final AtomicLong mensagens = new AtomicLong();
    static final String[] FASES = {"MANHA", "TARDE", "NOITE"};

    static final class Pessoa {
        int id, casa, trabalho;
        byte estado; // 0 S, 1 E, 2 I, 3 R
        short dias;
        boolean picadaHoje;
        void agir() {
            dias++;
            if (estado == 0 && picadaHoje) { estado = 1; dias = 0; }
            else if (estado == 1 && dias >= 5) { estado = 2; dias = 0; }
            else if (estado == 2 && dias >= 7) { estado = 3; dias = 0; }
            picadaHoje = false;
        }
    }

    static final class Mosquito {
        byte estado; short dias;
        void agir(double pPicarInfectado, SplittableRandom r) {
            dias++;
            if (r.nextDouble() < 0.1) { estado = 0; dias = 0; return; }
            if (estado == 0 && r.nextDouble() < pPicarInfectado) { estado = 1; dias = 0; }
            else if (estado == 1 && dias >= 10) { estado = 2; dias = 0; }
        }
    }

    static int destino(int casa, SplittableRandom r) {
        if (!rede) return r.nextInt(nCel);
        int k = r.nextInt(10); // 10 destinos possíveis por célula: 7 próximas + 3 "centros"
        if (k < 7) return (casa + 1 + k) % nCel;
        return k - 7; // células 0, 1 e 2 fazem o papel de centros
    }

    public static class Celula extends Agent {
        Pessoa[] ps; Mosquito[] ms; Map<Integer, Pessoa> porId = new HashMap<>();
        int idx, infVizinhas, visitantesInfectados;
        final SplittableRandom r = new SplittableRandom();
        final List<ACLMessage> visitas = new ArrayList<>();

        protected void setup() {
            idx = (Integer) getArguments()[0];
            int np = pessoas / nCel + (idx < pessoas % nCel ? 1 : 0);
            ps = new Pessoa[np];
            for (int i = 0; i < np; i++) {
                Pessoa p = new Pessoa();
                p.id = idx * 100000 + i; p.casa = idx;
                p.trabalho = r.nextDouble() < fracSai ? destino(idx, r) : idx;
                if (r.nextDouble() < 0.001) p.estado = 2;
                ps[i] = p; porId.put(p.id, p);
            }
            ms = new Mosquito[(int) Math.round(np * mosqPorPessoa)];
            for (int i = 0; i < ms.length; i++) ms[i] = new Mosquito();
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    String ont = m.getOntology();
                    if ("FASE".equals(ont)) fase(m);
                    else if ("VISITA".equals(ont)) visitas.add(m);
                    else if ("VOLTA".equals(ont)) {
                        ByteBuffer b = ByteBuffer.wrap(m.getByteSequenceContent());
                        while (b.hasRemaining()) porId.get(b.getInt()).picadaHoje = true;
                    } else infVizinhas += Integer.parseInt(m.getContent());
                }
            });
        }

        double fracMosqInfectados() {
            if (ms.length == 0) return 0.002;
            int inf = 0; for (Mosquito q : ms) if (q.estado == 2) inf++;
            return (double) inf / ms.length;
        }

        void enviar(int dest, String ont, byte[] conteudo) {
            ACLMessage m = new ACLMessage(ACLMessage.INFORM);
            m.addReceiver(new AID("c" + dest, AID.ISLOCALNAME));
            m.setOntology(ont);
            m.setByteSequenceContent(conteudo);
            send(m); mensagens.incrementAndGet();
        }

        void fase(ACLMessage pedido) {
            String f = pedido.getContent();
            if (f.equals("MANHA")) {
                // agrupa por destino as pessoas que saem e manda uma mensagem por destino (id + estado)
                Map<Integer, List<Pessoa>> grupos = new HashMap<>();
                for (Pessoa p : ps) if (p.trabalho != idx) grupos.computeIfAbsent(p.trabalho, k -> new ArrayList<>()).add(p);
                for (Map.Entry<Integer, List<Pessoa>> e : grupos.entrySet()) {
                    ByteBuffer b = ByteBuffer.allocate(e.getValue().size() * 5);
                    for (Pessoa p : e.getValue()) { b.putInt(p.id); b.put(p.estado); }
                    enviar(e.getKey(), "VISITA", b.array());
                }
            } else if (f.equals("TARDE")) {
                // os mosquitos desta célula picam os visitantes; devolve à origem quem foi picado
                double pMI = 0.3 * fracMosqInfectados();
                visitantesInfectados = 0;
                for (ACLMessage v : visitas) {
                    ByteBuffer in = ByteBuffer.wrap(v.getByteSequenceContent());
                    ByteBuffer out = ByteBuffer.allocate(in.remaining());
                    while (in.hasRemaining()) {
                        int id = in.getInt(); byte est = in.get();
                        if (est == 2) visitantesInfectados++;
                        if (est == 0 && r.nextDouble() < pMI) out.putInt(id);
                    }
                    if (out.position() > 0) {
                        byte[] arr = new byte[out.position()]; out.flip(); out.get(arr);
                        ACLMessage volta = new ACLMessage(ACLMessage.INFORM);
                        volta.addReceiver(v.getSender()); volta.setOntology("VOLTA"); volta.setByteSequenceContent(arr);
                        send(volta); mensagens.incrementAndGet();
                    }
                }
                visitas.clear();
            } else {
                // noite: picadas em casa, regras das pessoas e dos mosquitos, aviso às vizinhas
                double pMI = 0.3 * fracMosqInfectados();
                int infP = 0;
                for (Pessoa p : ps) {
                    if (p.trabalho == idx && p.estado == 0 && r.nextDouble() < pMI) p.picadaHoje = true;
                    p.agir();
                    if (p.estado == 2) infP++;
                }
                double fracPI = ps.length == 0 ? 0 : (infP + visitantesInfectados + infVizinhas / 8.0) / ps.length;
                for (Mosquito q : ms) q.agir(0.3 * fracPI, r);
                infVizinhas = 0;
                for (int d = 1; d <= 8; d++) {
                    ACLMessage inf = new ACLMessage(ACLMessage.INFORM);
                    inf.addReceiver(new AID("c" + ((idx + d) % nCel), AID.ISLOCALNAME));
                    inf.setContent(String.valueOf(infP));
                    send(inf); mensagens.incrementAndGet();
                }
            }
            ACLMessage resp = pedido.createReply();
            resp.setPerformative(ACLMessage.INFORM);
            send(resp); mensagens.incrementAndGet();
        }
    }

    public static class Coord extends Agent {
        int prontos, dia, fase;
        void anunciar() {
            prontos = 0;
            for (int i = 0; i < nCel; i++) {
                ACLMessage m = new ACLMessage(ACLMessage.REQUEST);
                m.addReceiver(new AID("c" + i, AID.ISLOCALNAME));
                m.setOntology("FASE"); m.setContent(FASES[fase]);
                send(m); mensagens.incrementAndGet();
            }
        }
        protected void setup() {
            addBehaviour(new OneShotBehaviour(this) { public void action() { anunciar(); } });
            addBehaviour(new CyclicBehaviour(this) {
                public void action() {
                    ACLMessage m = myAgent.receive();
                    if (m == null) { block(); return; }
                    if (++prontos == nCel) {
                        if (++fase == FASES.length) { fase = 0; dia++; }
                        if (dia < dias) anunciar(); else fim.countDown();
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
        nCel = Integer.parseInt(a[0]); pessoas = Integer.parseInt(a[1]);
        mosqPorPessoa = Double.parseDouble(a[2]); dias = Integer.parseInt(a[3]);
        fracSai = Double.parseDouble(a[4]); rede = a[5].equals("rede");
        Runtime rt = Runtime.instance();
        Profile p = new ProfileImpl();
        p.setParameter(Profile.GUI, "false");
        p.setParameter(Profile.LOCAL_PORT, "1599");
        AgentContainer c = rt.createMainContainer(p);
        for (int i = 0; i < nCel; i++) c.createNewAgent("c" + i, Celula.class.getName(), new Object[]{i}).start();
        Thread.sleep(500);
        mensagens.set(0);
        long t0 = System.nanoTime();
        c.createNewAgent("coord", Coord.class.getName(), null).start();
        boolean ok = fim.await(1800, TimeUnit.SECONDS);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.printf("RESULT destino=%s sai=%.0f%% mosq_por_pessoa=%.0f dias=%d ok=%s total_s=%.1f ms_por_dia=%.1f "
                        + "mensagens_por_dia=%d rss_mb=%d%n", a[5], fracSai * 100, mosqPorPessoa, dias, ok, ms / 1000.0,
                (double) ms / dias, mensagens.get() / dias, rssMb());
        System.exit(0);
    }
}
