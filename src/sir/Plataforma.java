package sir;

import jade.core.Profile;
import jade.core.ProfileImpl;
import jade.core.Runtime;
import jade.imtp.leap.JICP.JICPServer;
import jade.wrapper.ContainerController;

/** Cria a plataforma JADE do simulador; único lugar que configura a rede, usado pelo Main e pelos testes. */
public final class Plataforma {
    private Plataforma() {
    }

    /**
     * Container principal restrito a esta máquina. Profile.LOCAL_HOST só confere se o endereço é local; quem limita a
     * porta 1099 a 127.0.0.1 é ACCEPT_LOCAL_HOST_ONLY. Sem ela o JADE 4.6 escuta em todas as interfaces de rede, e
     * outra máquina da rede alcança a plataforma.
     */
    public static ContainerController criarContainerPrincipal() {
        Profile perfil = new ProfileImpl();
        perfil.setParameter(Profile.LOCAL_HOST, "127.0.0.1");
        perfil.setParameter(JICPServer.ACCEPT_LOCAL_HOST_ONLY, "true");
        perfil.setParameter(Profile.NO_MTP, "true");
        return Runtime.instance().createMainContainer(perfil);
    }
}
