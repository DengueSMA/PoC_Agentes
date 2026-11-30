package sir;

import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;

import java.util.HashMap;
import java.util.Map;

public class CelulaAgent extends Agent {
    private static final MessageTemplate DO_MODELO = MessageTemplate.MatchOntology(Mensagens.ONTOLOGIA);

    private int x, y, lado;
    private double s, i, r;

    private ACLMessage pedidoPendente;
    private int passoPendente;
    private int esperadas;

    // Exposições recebidas, por conversa do passo. Cada tentativa de um passo (a original e as
    // refeitas numa recuperação) tem uma conversa própria, então uma exposição atrasada de uma
    // tentativa que falhou nunca é somada na tentativa seguinte.
    private final Map<String, double[]> exposicoes = new HashMap<>();

    @Override
    protected void setup() {
        Object[] args = getArguments();
        if (args == null || args.length < 6) {
            System.err.println(getLocalName() + ": argumentos insuficientes");
            doDelete();
            return;
        }
        x = (Integer) args[0];
        y = (Integer) args[1];
        lado = (Integer) args[2];
        s = (Double) args[3];
        i = (Double) args[4];
        r = (Double) args[5];

        addBehaviour(new CyclicBehaviour(this) {
            @Override
            public void action() {
                ACLMessage msg = myAgent.receive(DO_MODELO);
                if (msg == null) {
                    block();
                    return;
                }
                // Conteúdo malformado é descartado com aviso, em vez de derrubar a célula.
                try {
                    switch (msg.getPerformative()) {
                        case ACLMessage.REQUEST -> {
                            if (Mensagens.ehReinicio(msg.getConversationId())) {
                                tratarReinicio(msg);
                            } else {
                                tratarPasso(msg);
                            }
                        }
                        case ACLMessage.INFORM -> tratarExposicao(msg);
                        default -> {
                            ACLMessage resposta = msg.createReply();
                            resposta.setPerformative(ACLMessage.NOT_UNDERSTOOD);
                            send(resposta);
                        }
                    }
                } catch (RuntimeException e) {
                    System.err.println(getLocalName() + ": mensagem descartada de " + msg.getSender().getLocalName()
                            + " (" + e.getClass().getSimpleName() + "): " + Mensagens.resumo(msg.getContent()));
                }
            }
        });
    }

    private void tratarPasso(ACLMessage pedido) {
        String[] campos = Mensagens.campos(pedido.getContent());
        int t = Integer.parseInt(campos[0]);
        boolean propagar = Boolean.parseBoolean(campos[1]);

        // Envia antes de atualizar: as vizinhas precisam do i(t-1).
        if (propagar) {
            enviarExposicoes(t, pedido.getConversationId());
        }
        pedidoPendente = pedido;
        passoPendente = t;
        esperadas = Integer.parseInt(campos[2]);
        tentarConcluir();
    }

    private void tratarReinicio(ACLMessage pedido) {
        String[] campos = Mensagens.campos(pedido.getContent());
        s = Double.parseDouble(campos[0]);
        i = Double.parseDouble(campos[1]);
        r = Double.parseDouble(campos[2]);
        exposicoes.clear();
        pedidoPendente = null;

        ACLMessage resposta = pedido.createReply();
        resposta.setPerformative(ACLMessage.INFORM);
        resposta.setContent(Mensagens.estado(0, s, i, r));
        send(resposta);
    }

    private void enviarExposicoes(int t, String conversaDoPasso) {
        ACLMessage exposicao = new ACLMessage(ACLMessage.INFORM);
        exposicao.setOntology(Mensagens.ONTOLOGIA);
        exposicao.setConversationId(conversaDoPasso);
        exposicao.setContent(Mensagens.exposicao(t, i));
        for (Vizinhanca v : Vizinhanca.values()) {
            if (Vizinhanca.dentro(x + v.dx, y + v.dy, lado)) {
                exposicao.addReceiver(Mensagens.aidCelula(x + v.dx, y + v.dy));
            }
        }
        send(exposicao);
    }

    private void tratarExposicao(ACLMessage msg) {
        String[] campos = Mensagens.campos(msg.getContent());
        double iVizinha = Double.parseDouble(campos[1]);

        // Pode chegar antes do REQUEST do mesmo passo: fica guardada até lá.
        double[] acumulado = exposicoes.computeIfAbsent(msg.getConversationId(), k -> new double[2]);
        acumulado[0] += Parametros.MU * iVizinha;
        acumulado[1]++;
        tentarConcluir();
    }

    private void tentarConcluir() {
        if (pedidoPendente == null) {
            return;
        }
        double[] acumulado = exposicoes.getOrDefault(pedidoPendente.getConversationId(), new double[2]);
        if (acumulado[1] < esperadas) {
            return;
        }
        // O próximo passo só começa depois que todas as células responderem, então nada guardado
        // aqui pertence a ele: o que sobrar são exposições de tentativas abandonadas.
        exposicoes.clear();

        double[] novo = Regra.aplicar(s, i, r, acumulado[0]);
        s = novo[0];
        i = novo[1];
        r = novo[2];

        ACLMessage resposta = pedidoPendente.createReply();
        resposta.setPerformative(Regra.valido(s, i, r) ? ACLMessage.INFORM : ACLMessage.FAILURE);
        resposta.setContent(Mensagens.estado(passoPendente, s, i, r));
        send(resposta);
        pedidoPendente = null;
    }
}
