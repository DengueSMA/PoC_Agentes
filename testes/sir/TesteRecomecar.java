package sir;

import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.wrapper.AgentController;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.*;

public class TesteRecomecar {
    static final BlockingQueue<String> eventos = new LinkedBlockingQueue<>();
    public static void main(String[] args) throws Exception {
        Parametros p = Parametros.deArgumentos(new String[]{"lado=50", "passos=35", "intervalo=0", "janela=true"});
        Profile perfil = new ProfileImpl();
        perfil.setParameter(Profile.LOCAL_HOST, "127.0.0.1");
        perfil.setParameter(Profile.NO_MTP, "true");
        var container = Runtime.instance().createMainContainer(perfil);
        OuvinteSimulacao ouvinte = new OuvinteSimulacao() {
            public void passoConcluido(Instantaneo inst) { eventos.add("passo " + inst.t()); }
            public void simulacaoConcluida() { eventos.add("fim"); }
        };
        AgentController c = container.createNewAgent("coordenador", CoordenadorAgent.class.getName(),
                new Object[]{p, List.of(new ExportadorCsv(Path.of("saida")), ouvinte)});
        c.start();
        esperar("passo 0");
        c.putO2AObject(CoordenadorAgent.COMANDO_ALTERNAR, AgentController.ASYNC);   // Iniciar
        esperar("passo 10");
        c.putO2AObject(CoordenadorAgent.COMANDO_RECOMECAR, AgentController.ASYNC);  // Recomeçar no meio
        String ev;
        int extras = 0;
        while (!(ev = proximo()).equals("passo 0")) extras++;
        System.out.println("TESTE 1: recomeço no meio OK (" + extras + " passo(s) em andamento terminaram antes)");
        c.putO2AObject(CoordenadorAgent.COMANDO_ALTERNAR, AgentController.ASYNC);
        esperar("fim");
        System.out.println("TESTE 2: rodou até o fim depois do recomeço");
        c.putO2AObject(CoordenadorAgent.COMANDO_RECOMECAR, AgentController.ASYNC);  // Recomeçar após concluída
        esperar("passo 0");
        c.putO2AObject(CoordenadorAgent.COMANDO_ALTERNAR, AgentController.ASYNC);
        esperar("fim");
        System.out.println("TESTE 3: recomeço após concluída rodou até o fim de novo");
        System.exit(0);
    }
    static String proximo() throws Exception {
        String e = eventos.poll(60, TimeUnit.SECONDS);
        if (e == null) { System.out.println("FALHA: timeout"); System.exit(2); }
        return e;
    }
    static void esperar(String alvo) throws Exception { while (!proximo().equals(alvo)) { } }
}
