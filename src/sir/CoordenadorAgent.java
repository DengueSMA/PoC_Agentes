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
    public static final String COMANDO_RECOMECAR = "recomecar";

    private Parametros parametros;
    private List<OuvinteSimulacao> ouvintes;
    private double[][] s, i, r;

    private int t = 0;
    private boolean rodando;
    private boolean concluida;
    private boolean reinicioPendente;
    private int reinicios = 0;

    private String conversaAtual;
    private String conversaComAviso;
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
                if (aguardandoRespostas) {
                    return;
                }
                if (reinicioPendente) {
                    iniciarReinicio();
                    return;
                }
                if (!rodando || concluida) {
                    return;
                }
                if (t >= parametros.passos()) {
                    concluida = true;
                    finalizar();
                    return;
                }
                iniciarPasso();
            }
        });
        addBehaviour(new ColetarEstados());
    }

    private double[] estadoInicial(int x, int y) {
        boolean centro = x == parametros.centro() && y == parametros.centro();
        return centro ? Parametros.ESTADO_CENTRO.clone() : new double[]{1.0, 0.0, 0.0};
    }

    private void criarCelulas() {
        int lado = parametros.lado();
        s = new double[lado][lado];
        i = new double[lado][lado];
        r = new double[lado][lado];
        ContainerController container = getContainerController();
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                double[] inicial = estadoInicial(x, y);
                s[x][y] = inicial[0];
                i[x][y] = inicial[1];
                r[x][y] = inicial[2];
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
            } else if (COMANDO_RECOMECAR.equals(comando)) {
                rodando = false;
                reinicioPendente = true; // só depois que o passo em andamento terminar
            }
        }
    }

    private ACLMessage novoPedido(String conversa, String conteudo, int x, int y) {
        ACLMessage pedido = new ACLMessage(ACLMessage.REQUEST);
        pedido.setProtocol(FIPANames.InteractionProtocol.FIPA_REQUEST);
        pedido.setOntology(Mensagens.ONTOLOGIA);
        pedido.setConversationId(conversa);
        pedido.setContent(conteudo);
        pedido.addReceiver(Mensagens.aidCelula(x, y));
        return pedido;
    }

    private void comecarConversa(String conversa) {
        conversaAtual = conversa;
        respostasEsperadas = 0;
        respostasRecebidas = 0;
        mensagensPasso = 0;
        inicioPasso = System.currentTimeMillis();
    }

    private void iniciarPasso() {
        int proximo = t + 1;
        int lado = parametros.lado();
        comecarConversa(Mensagens.CONVERSA_PASSO + proximo);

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
                send(novoPedido(conversaAtual, Mensagens.passo(proximo, propagar, esperadas), x, y));
                respostasEsperadas++;
                mensagensPasso += 2 + (propagar ? vizinhasValidas : 0);
            }
        }
        aguardandoRespostas = true;
    }

    private void iniciarReinicio() {
        reinicioPendente = false;
        comecarConversa(Mensagens.CONVERSA_REINICIAR + (++reinicios));
        int lado = parametros.lado();
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                double[] inicial = estadoInicial(x, y);
                send(novoPedido(conversaAtual, Mensagens.reiniciar(inicial[0], inicial[1], inicial[2]), x, y));
                respostasEsperadas++;
            }
        }
        aguardandoRespostas = true;
    }

    // Mensagem da conversa atual que não veio de uma célula. Na prática é o AMS do JADE avisando
    // que não encontrou uma célula (FAILURE "Agent not found"): acontece ao fechar o programa no
    // meio de um passo, ou se uma célula morrer. Sem o estado dela o passo não fecha, então a
    // simulação pausa com um aviso, em vez de derrubar o coordenador ou inventar valores.
    private void avisarMensagemInesperada(ACLMessage msg) {
        if (conversaAtual.equals(conversaComAviso)) {
            return; // um aviso por conversa basta
        }
        conversaComAviso = conversaAtual;
        rodando = false;
        System.err.println("Coordenador: mensagem inesperada de " + msg.getSender().getLocalName()
                + " (" + ACLMessage.getPerformative(msg.getPerformative()) + ") na conversa " + conversaAtual
                + "; simulação pausada. Conteúdo: " + msg.getContent());
    }

    private class ColetarEstados extends CyclicBehaviour {
        @Override
        public void action() {
            if (conversaAtual == null) {
                block();
                return;
            }
            MessageTemplate daConversa = MessageTemplate.and(
                    MessageTemplate.MatchOntology(Mensagens.ONTOLOGIA),
                    MessageTemplate.MatchConversationId(conversaAtual));
            ACLMessage msg = receive(daConversa);
            if (msg == null) {
                block();
                return;
            }
            if (!Mensagens.ehCelula(msg.getSender())) {
                avisarMensagemInesperada(msg);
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
                aguardandoRespostas = false;
                if (conversaAtual.startsWith(Mensagens.CONVERSA_REINICIAR)) {
                    t = 0;
                    concluida = false;
                    mensagensPasso = 0;
                    System.out.println("Simulação reiniciada.");
                } else {
                    t++;
                }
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
