package sir;

import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.wrapper.ContainerController;

import java.util.List;

public class CoordenadorAgent extends Agent {
    public static final String COMANDO_ALTERNAR = "alternar";

    private Parametros parametros;
    private List<OuvinteSimulacao> ouvintes;
    private double[][] s, i, r;

    private int t = 0;
    private boolean rodando;
    private boolean aguardandoRespostas;
    private int respostasEsperadas;
    private int respostasRecebidas;
    private long mensagensPasso;
    private long inicioPasso;

    @Override
    @SuppressWarnings("unchecked")
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length < 2) {
            System.err.println("Coordenador: argumentos insuficientes");
            doDelete();
            return;
        }
        parametros = (Parametros) args[0];
        ouvintes = (List<OuvinteSimulacao>) args[1];
        setEnabledO2ACommunication(true, 0);

        criarCelulas();
        notificar(0);
        rodando = !parametros.janela();
        System.out.println("Coordenador: " + parametros.lado() * parametros.lado() + " células criadas.");

        addBehaviour(new TickerBehaviour(this, Math.max(1, parametros.intervaloMs())) {
            @Override
            protected void onTick() {
                lerComandos();
                if (!rodando || aguardandoRespostas) {
                    return;
                }
                if (t >= parametros.passos()) {
                    finalizar();
                    stop();
                    return;
                }
                iniciarPasso();
            }
        });
        addBehaviour(new ColetarEstados());
    }

    private void criarCelulas() {
        int lado = parametros.lado();
        s = new double[lado][lado];
        i = new double[lado][lado];
        r = new double[lado][lado];
        int c = parametros.centro();
        ContainerController container = getContainerController();
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                boolean centro = x == c && y == c;
                s[x][y] = centro ? Parametros.ESTADO_CENTRO[0] : 1.0;
                i[x][y] = centro ? Parametros.ESTADO_CENTRO[1] : 0.0;
                r[x][y] = centro ? Parametros.ESTADO_CENTRO[2] : 0.0;
                try {
                    container.createNewAgent(Mensagens.nomeCelula(x, y), CelulaAgent.class.getName(),
                            new Object[]{x, y, lado, s[x][y], i[x][y], r[x][y]}).start();
                } catch (Exception e) {
                    throw new IllegalStateException("Falha ao criar " + Mensagens.nomeCelula(x, y), e);
                }
            }
        }
    }

    private void lerComandos() {
        Object comando;
        while ((comando = getO2AObject()) != null) {
            if (COMANDO_ALTERNAR.equals(comando)) {
                rodando = !rodando;
            }
        }
    }

    private void iniciarPasso() {
        int proximo = t + 1;
        int lado = parametros.lado();
        respostasEsperadas = 0;
        respostasRecebidas = 0;
        mensagensPasso = 0;
        inicioPasso = System.currentTimeMillis();

        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                boolean propagar = i[x][y] > 0;
                int esperadas = 0;
                int vizinhasValidas = 0;
                for (Vizinhanca v : Vizinhanca.values()) {
                    int nx = x + v.dx, ny = y + v.dy;
                    if (Vizinhanca.dentro(nx, ny, lado)) {
                        vizinhasValidas++;
                        if (i[nx][ny] > 0) {
                            esperadas++;
                        }
                    }
                }
                if (!propagar && esperadas == 0) {
                    continue;
                }
                ACLMessage pedido = new ACLMessage(ACLMessage.REQUEST);
                pedido.setProtocol(FIPANames.InteractionProtocol.FIPA_REQUEST);
                pedido.setOntology(Mensagens.ONTOLOGIA);
                pedido.setConversationId(Mensagens.CONVERSA_PASSO + proximo);
                pedido.setContent(Mensagens.passo(proximo, propagar, esperadas));
                pedido.addReceiver(Mensagens.aidCelula(x, y));
                send(pedido);
                respostasEsperadas++;
                mensagensPasso += 2 + (propagar ? vizinhasValidas : 0);
            }
        }
        aguardandoRespostas = true;
    }

    private class ColetarEstados extends CyclicBehaviour {
        @Override
        public void action() {
            MessageTemplate doPasso = MessageTemplate.and(
                    MessageTemplate.MatchOntology(Mensagens.ONTOLOGIA),
                    MessageTemplate.MatchConversationId(Mensagens.CONVERSA_PASSO + (t + 1)));
            ACLMessage msg = receive(doPasso);
            if (msg == null) {
                block();
                return;
            }
            String[] nome = msg.getSender().getLocalName().split("-");
            int x = Integer.parseInt(nome[1]);
            int y = Integer.parseInt(nome[2]);
            String[] campos = Mensagens.campos(msg.getContent());
            s[x][y] = Double.parseDouble(campos[1]);
            i[x][y] = Double.parseDouble(campos[2]);
            r[x][y] = Double.parseDouble(campos[3]);
            if (msg.getPerformative() == ACLMessage.FAILURE) {
                System.err.println("Proporção inválida em " + msg.getSender().getLocalName()
                        + ": " + msg.getContent() + " (simulação pausada)");
                rodando = false;
            }
            respostasRecebidas++;
            if (respostasRecebidas == respostasEsperadas) {
                t++;
                aguardandoRespostas = false;
                notificar(System.currentTimeMillis() - inicioPasso);
            }
        }
    }

    private void notificar(long duracaoMs) {
        Instantaneo instantaneo = Instantaneo.de(t, s, i, r, t == 0 ? 0 : mensagensPasso, duracaoMs);
        for (OuvinteSimulacao ouvinte : ouvintes) {
            ouvinte.passoConcluido(instantaneo);
        }
    }

    private void finalizar() {
        System.out.println("Simulação concluída em t = " + t + ".");
        for (OuvinteSimulacao ouvinte : ouvintes) {
            ouvinte.simulacaoConcluida();
        }
    }
}
