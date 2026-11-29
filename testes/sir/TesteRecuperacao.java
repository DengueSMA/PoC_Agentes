package sir;

import jade.core.*;
import jade.core.Runtime;
import jade.wrapper.*;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class TesteRecuperacao {
    static ContainerController c;
    static long PAUSA_ALGOZ = Long.getLong("pausaAlgoz", 5);

    static boolean existe(String n) {
        try { c.getAgent(n); return true; } catch (ControllerException e) { return false; }
    }

    static void matar(String n) {
        try { c.getAgent(n).kill(); } catch (Exception e) { }
    }

    public static void main(String[] a) throws Exception {
        String modo = a[0];
        String limite = modo.equals("travada") ? "2000" : "10000";
        Parametros p = Parametros.deArgumentos(new String[]{"lado=50", "passos=35", "intervalo=0", "janela=false", "limite=" + limite});
        Profile pf = new ProfileImpl();
        pf.setParameter(Profile.LOCAL_HOST, "127.0.0.1");
        pf.setParameter(Profile.NO_MTP, "true");
        c = Runtime.instance().createMainContainer(pf);
        AtomicInteger ultimo = new AtomicInteger();
        CountDownLatch fim = new CountDownLatch(1);
        CountDownLatch erro = new CountDownLatch(1);
        OuvinteSimulacao o = new OuvinteSimulacao() {
            public void passoConcluido(Instantaneo i) { ultimo.set(i.t()); }
            public void simulacaoConcluida() { fim.countDown(); }
            public void registro(Nivel n, String t) { if (n == Nivel.ERRO) erro.countDown(); }
        };
        AgentController coord = c.createNewAgent("coordenador", CoordenadorAgent.class.getName(),
                new Object[]{p, List.of(new ExportadorCsv(Path.of("saida")), o)});
        coord.start();
        while (ultimo.get() < 5) Thread.sleep(2);
        switch (modo) {
            case "morte1" -> matar("celula-25-24");
            case "morte3" -> { matar("celula-25-24"); matar("celula-26-26"); matar("celula-23-25"); }
            case "travada" -> c.getAgent("celula-25-24").suspend();
            case "persistente" -> {
                AtomicBoolean atacar = new AtomicBoolean(true);
                Thread algoz = new Thread(() -> {
                    while (atacar.get()) {
                        if (existe("celula-25-24")) matar("celula-25-24");
                        try { Thread.sleep(PAUSA_ALGOZ); } catch (InterruptedException e) { return; }
                    }
                });
                algoz.start();
                System.out.println("TESTE: falha persistente sinalizada? " + erro.await(90, TimeUnit.SECONDS));
                atacar.set(false);
                algoz.join();
                Thread.sleep(500);
                System.out.println("TESTE: pausado em t=" + ultimo.get() + "; mandando Continuar");
                coord.putO2AObject(CoordenadorAgent.COMANDO_ALTERNAR, AgentController.ASYNC);
            }
            default -> throw new IllegalArgumentException(modo);
        }
        System.out.println("TESTE: falha injetada (" + modo + ") depois do passo " + ultimo.get());
        boolean ok = fim.await(120, TimeUnit.SECONDS);
        System.out.println("TESTE: concluiu = " + ok + ", t final = " + ultimo.get());
        System.exit(ok ? 0 : 2);
    }
}
