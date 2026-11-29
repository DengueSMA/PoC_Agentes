package sir;
import jade.core.*; import jade.core.Runtime; import jade.wrapper.AgentController; import java.util.*;
public class Estresse {
    public static void main(String[] a) throws Exception {
        Parametros p = Parametros.deArgumentos(new String[]{"lado=50","passos=60","intervalo=" + a[0],"janela=true"});
        Profile pf = new ProfileImpl(); pf.setParameter(Profile.LOCAL_HOST,"127.0.0.1"); pf.setParameter(Profile.NO_MTP,"true");
        var c = Runtime.instance().createMainContainer(pf);
        OuvinteSimulacao o = new OuvinteSimulacao(){ public void passoConcluido(Instantaneo i){} public void simulacaoConcluida(){ System.out.println("fim"); } };
        AgentController ag = c.createNewAgent("coordenador", CoordenadorAgent.class.getName(), new Object[]{p, List.of(o)});
        ag.start(); Thread.sleep(Long.parseLong(a[2]));
        Random r = new Random(Long.parseLong(a[1]));
        for (int k = 0; k < 80; k++) {
            Thread.sleep(r.nextInt(400));
            String cmd = r.nextInt(3) == 0 ? CoordenadorAgent.COMANDO_RECOMECAR : CoordenadorAgent.COMANDO_ALTERNAR;
            ag.putO2AObject(cmd, AgentController.ASYNC);
        }
        System.out.println("ESTRESSE FIM"); System.exit(0);
    }
}
