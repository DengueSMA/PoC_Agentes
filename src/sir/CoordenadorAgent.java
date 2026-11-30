package sir;

import jade.core.AID;
import jade.core.Agent;
import jade.core.behaviours.CyclicBehaviour;
import jade.core.behaviours.TickerBehaviour;
import jade.domain.FIPANames;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.wrapper.ContainerController;
import jade.wrapper.ControllerException;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import sir.OuvinteSimulacao.Nivel;

/**
 * Conduz a simulação passo a passo e, se células deixarem de responder, recupera a execução:
 * recria as células mortas, restaura as células do passo ao estado salvo no início dele e refaz o
 * passo. O resultado fica igual ao de uma execução sem falha, e tudo vai para o registro
 * (saida/execucao.log e a coluna "recuperacoes" de saida/serie.csv).
 */
public class CoordenadorAgent extends Agent {
    public static final String COMANDO_ALTERNAR = "alternar";
    public static final String COMANDO_RECOMECAR = "recomecar";
    /** Recuperações seguidas da mesma conversa antes de desistir e pausar. */
    public static final int MAX_TENTATIVAS = 3;
    /** Espera depois do aviso de célula inexistente, para as respostas em trânsito chegarem. */
    private static final long CARENCIA_FALHA_MS = 300;
    private static final int MAX_NOMES_NO_REGISTRO = 10;
    private static final MessageTemplate DO_MODELO = MessageTemplate.MatchOntology(Mensagens.ONTOLOGIA);

    // Ao fechar o programa (janela, Ctrl+C, System.exit) as células morrem por causa do encerramento:
    // isso não é falha a recuperar, e não deve aparecer no registro como recuperação.
    private static volatile boolean jvmEncerrando = false;

    private static final long PRAZO_JADE_MS = 5_000;
    private static final ExecutorService AUXILIAR_JADE = Executors.newCachedThreadPool(tarefa -> {
        Thread thread = new Thread(tarefa, "auxiliar-jade");
        thread.setDaemon(true);
        return thread;
    });

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> jvmEncerrando = true));
    }

    private volatile boolean encerrando = false;

    private Parametros parametros;
    private List<OuvinteSimulacao> ouvintes;
    private double[][] s, i, r;

    private int t = 0;
    private boolean rodando;
    private boolean concluida;
    private boolean reinicioPendente;
    private int reinicios = 0;
    private int numeroConversa = 0;

    // Conversa em andamento: um passo, um reinício (Recomeçar) ou uma restauração (recuperação).
    private String conversaAtual;
    private boolean aguardandoRespostas;
    private boolean[][] pedido;
    private boolean[][] respondeu;
    private int respostasEsperadas;
    private int respostasRecebidas;
    private long mensagensPasso;
    private long inicioConversa;

    // Recuperação
    private double[][] sPasso, iPasso, rPasso;   // estado no início do passo em andamento (ponto de retorno)
    private boolean[][] celulasDoPasso;          // células chamadas no passo em andamento
    private double[][] sAlvo, iAlvo, rAlvo;      // estado que o reinício ou a restauração em andamento impõe
    private long momentoFalha = -1;              // quando o JADE avisou que uma célula não existe
    private String motivoFalha;
    private int tentativas = 0;                  // recuperações seguidas da conversa atual
    private int recuperacoesNoPasso = 0;
    private boolean restauracaoPendente;         // depois de uma falha persistente num passo
    private boolean reinicioIncompleto;          // depois de uma falha persistente num reinício
    private int totalRecuperacoes = 0;           // desde o início ou o último Recomeçar
    private final TreeSet<Integer> passosRecuperados = new TreeSet<>();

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
        registrar(Nivel.INFO, descreverInicio("Início"));
        notificar(0);
        rodando = !parametros.janela();
        System.out.println("Coordenador: " + parametros.lado() * parametros.lado() + " células criadas.");

        addBehaviour(new TickerBehaviour(this, Math.max(1, parametros.intervaloMs())) {
            @Override
            protected void onTick() {
                lerComandos();
                if (aguardandoRespostas) {
                    verificarFalha();
                    return;
                }
                if (reinicioPendente || (reinicioIncompleto && rodando)) {
                    iniciarReinicio();
                    return;
                }
                if (!rodando || concluida) {
                    return;
                }
                if (restauracaoPendente) {
                    iniciarRestauracao();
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
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                double[] inicial = estadoInicial(x, y);
                s[x][y] = inicial[0];
                i[x][y] = inicial[1];
                r[x][y] = inicial[2];
                if (!criarCelula(x, y, s[x][y], i[x][y], r[x][y])) {
                    throw new IllegalStateException("Falha ao criar " + Mensagens.nomeCelula(x, y));
                }
            }
        }
    }

    private boolean criarCelula(int x, int y, double sc, double ic, double rc) {
        ContainerController container = getContainerController();
        // Logo depois de uma célula morrer, o nome dela pode levar um instante para ser liberado.
        for (int tentativa = 0; tentativa < 20; tentativa++) {
            // A criação roda numa thread auxiliar com prazo: se a célula for morta entre a criação e o
            // start(), o JADE 4.6 pode esperar para sempre por uma trava interna (LADT). Com o prazo, o
            // coordenador desiste dessa célula e registra a falha em vez de congelar.
            Future<?> criacao = AUXILIAR_JADE.submit(() -> {
                container.createNewAgent(Mensagens.nomeCelula(x, y), CelulaAgent.class.getName(),
                        new Object[]{x, y, parametros.lado(), sc, ic, rc}).start();
                return null;
            });
            try {
                criacao.get(PRAZO_JADE_MS, TimeUnit.MILLISECONDS);
                return true;
            } catch (TimeoutException e) {
                criacao.cancel(true);
                return false;
            } catch (ExecutionException e) {
                dormir(100); // por exemplo, o nome ainda em uso
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private void lerComandos() {
        Object comando;
        while ((comando = getO2AObject()) != null) {
            if (COMANDO_ALTERNAR.equals(comando)) {
                rodando = !rodando;
            } else if (COMANDO_RECOMECAR.equals(comando)) {
                rodando = false;
                reinicioPendente = true; // só depois que a conversa em andamento terminar
            }
        }
    }

    // ---------------------------------------------------------------- conversas

    private ACLMessage novoPedido(String conversa, String conteudo, int x, int y) {
        ACLMessage msg = new ACLMessage(ACLMessage.REQUEST);
        msg.setProtocol(FIPANames.InteractionProtocol.FIPA_REQUEST);
        msg.setOntology(Mensagens.ONTOLOGIA);
        msg.setConversationId(conversa);
        msg.setContent(conteudo);
        msg.addReceiver(Mensagens.aidCelula(x, y));
        return msg;
    }

    // Cada conversa tem um identificador único, inclusive cada tentativa do mesmo passo: respostas e
    // exposições atrasadas de uma tentativa abandonada nunca se misturam com a seguinte.
    private void comecarConversa(String prefixo) {
        int lado = parametros.lado();
        conversaAtual = prefixo + "#" + (++numeroConversa);
        pedido = new boolean[lado][lado];
        respondeu = new boolean[lado][lado];
        respostasEsperadas = 0;
        respostasRecebidas = 0;
        mensagensPasso = 0;
        inicioConversa = System.currentTimeMillis();
        momentoFalha = -1;
        motivoFalha = null;
    }

    private void pedir(int x, int y, String conteudo) {
        send(novoPedido(conversaAtual, conteudo, x, y));
        pedido[x][y] = true;
        respostasEsperadas++;
    }

    private void iniciarPasso() {
        int proximo = t + 1;
        int lado = parametros.lado();
        sPasso = Instantaneo.copiar(s);
        iPasso = Instantaneo.copiar(i);
        rPasso = Instantaneo.copiar(r);
        comecarConversa(Mensagens.CONVERSA_PASSO + proximo);
        celulasDoPasso = pedido;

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
                pedir(x, y, Mensagens.passo(proximo, propagar, esperadas));
                mensagensPasso += 2 + (propagar ? vizinhasValidas : 0);
            }
        }
        aguardandoRespostas = true;
        if (respostasEsperadas == 0) {
            concluirConversa();
        }
    }

    private void iniciarReinicio() {
        if (reinicioPendente) { // um Recomeçar novo, não a repetição de um que falhou
            tentativas = 0;
        }
        reinicioPendente = false;
        reinicioIncompleto = false;
        restauracaoPendente = false;
        int lado = parametros.lado();
        sAlvo = new double[lado][lado];
        iAlvo = new double[lado][lado];
        rAlvo = new double[lado][lado];
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                double[] inicial = estadoInicial(x, y);
                sAlvo[x][y] = inicial[0];
                iAlvo[x][y] = inicial[1];
                rAlvo[x][y] = inicial[2];
            }
        }
        comecarConversa(Mensagens.CONVERSA_REINICIAR + (++reinicios));
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                pedir(x, y, Mensagens.reiniciar(sAlvo[x][y], iAlvo[x][y], rAlvo[x][y]));
            }
        }
        aguardandoRespostas = true;
    }

    // Leva as células do passo em andamento de volta ao estado salvo no início dele.
    private void iniciarRestauracao() {
        restauracaoPendente = false;
        sAlvo = sPasso;
        iAlvo = iPasso;
        rAlvo = rPasso;
        int lado = parametros.lado();
        comecarConversa(Mensagens.CONVERSA_RECUPERAR + (t + 1));
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                if (celulasDoPasso[x][y]) {
                    pedir(x, y, Mensagens.reiniciar(sAlvo[x][y], iAlvo[x][y], rAlvo[x][y]));
                }
            }
        }
        aguardandoRespostas = true;
        if (respostasEsperadas == 0) {
            concluirConversa();
        }
    }

    private class ColetarEstados extends CyclicBehaviour {
        @Override
        public void action() {
            ACLMessage msg = receive(DO_MODELO);
            if (msg == null) {
                block();
                return;
            }
            if (conversaAtual == null || !conversaAtual.equals(msg.getConversationId())) {
                return; // sobra de uma conversa encerrada ou abandonada: descartada
            }
            AID remetente = msg.getSender();
            if (!Mensagens.ehCelula(remetente)) {
                // Em geral o AMS do JADE avisando "Agent not found": uma célula da conversa não existe.
                if (momentoFalha < 0) {
                    momentoFalha = System.currentTimeMillis();
                    motivoFalha = "o JADE avisou que uma célula não existe ("
                            + ACLMessage.getPerformative(msg.getPerformative()) + " de " + remetente.getLocalName() + ")";
                }
                return;
            }
            // Lê tudo antes de mudar o estado: uma resposta malformada é descartada com aviso, sem derrubar o
            // coordenador. A célula fica sem resposta e o tempo-limite a recupera.
            int x, y;
            double sNovo, iNovo, rNovo;
            try {
                String[] nome = remetente.getLocalName().split("-");
                x = Integer.parseInt(nome[1]);
                y = Integer.parseInt(nome[2]);
                int lado = parametros.lado();
                if (x < 0 || y < 0 || x >= lado || y >= lado) {
                    throw new IllegalArgumentException("célula fora da grade");
                }
                String[] campos = Mensagens.campos(msg.getContent());
                sNovo = Double.parseDouble(campos[1]);
                iNovo = Double.parseDouble(campos[2]);
                rNovo = Double.parseDouble(campos[3]);
            } catch (RuntimeException e) {
                System.err.println("Coordenador: resposta descartada de " + remetente.getLocalName() + " ("
                        + e.getClass().getSimpleName() + "): " + Mensagens.resumo(msg.getContent()));
                return;
            }
            if (!pedido[x][y] || respondeu[x][y]) {
                return;
            }
            respondeu[x][y] = true;
            s[x][y] = sNovo;
            i[x][y] = iNovo;
            r[x][y] = rNovo;
            if (msg.getPerformative() == ACLMessage.FAILURE) {
                registrar(Nivel.ERRO, "Proporção inválida em " + remetente.getLocalName() + ": "
                        + msg.getContent() + " (simulação pausada)");
                rodando = false;
            }
            respostasRecebidas++;
            if (respostasRecebidas == respostasEsperadas) {
                concluirConversa();
            }
        }
    }

    private void concluirConversa() {
        aguardandoRespostas = false;
        long duracao = System.currentTimeMillis() - inicioConversa;
        if (!conversaAtual.startsWith(Mensagens.CONVERSA_RECUPERAR)) {
            // Uma restauração bem-sucedida não conta como sucesso: o passo ainda precisa ser refeito.
            tentativas = 0;
        }
        if (conversaAtual.startsWith(Mensagens.CONVERSA_REINICIAR)) {
            t = 0;
            concluida = false;
            mensagensPasso = 0;
            recuperacoesNoPasso = 0;
            totalRecuperacoes = 0;
            passosRecuperados.clear();
            // Fecha o registro da execução anterior; o t = 0 abre a pasta da nova, que recebe o início.
            registrar(Nivel.INFO, "Recomeçar: esta execução termina aqui; a nova segue em outra pasta.");
            notificar(duracao);
            registrar(Nivel.INFO, descreverInicio("Início (Recomeçar)"));
        } else if (conversaAtual.startsWith(Mensagens.CONVERSA_RECUPERAR)) {
            registrar(Nivel.RECUPERACAO, "Passo " + (t + 1) + ": células restauradas ao estado de t = " + t
                    + "; o passo será refeito.");
        } else {
            t++;
            if (recuperacoesNoPasso > 0) {
                registrar(Nivel.RECUPERACAO, "Passo " + t + " concluído após " + recuperacoesNoPasso
                        + " recuperação(ões).");
            }
            notificar(duracao);
            recuperacoesNoPasso = 0;
        }
    }

    // ---------------------------------------------------------------- recuperação

    @Override
    protected void takeDown() {
        encerrando = true; // a plataforma está desligando este agente
    }

    private void verificarFalha() {
        if (jvmEncerrando || encerrando) {
            return;
        }
        long agora = System.currentTimeMillis();
        if (momentoFalha >= 0 && agora - momentoFalha >= CARENCIA_FALHA_MS) {
            recuperar(motivoFalha);
        } else if (agora - inicioConversa > parametros.limiteMs()) {
            recuperar("sem resposta em " + parametros.limiteMs() + " ms");
        }
    }

    private void recuperar(String motivo) {
        boolean ehPasso = conversaAtual.startsWith(Mensagens.CONVERSA_PASSO);
        boolean ehReinicio = conversaAtual.startsWith(Mensagens.CONVERSA_REINICIAR);
        String etapa = ehReinicio ? "Recomeçar" : "Passo " + (t + 1);
        tentativas++;

        // Quem não respondeu: morta (não existe mais), travada (existe, mas nem a uma restauração
        // responde) ou só esperando a exposição de uma vizinha que falhou (será restaurada).
        List<int[]> mortas = new ArrayList<>(), travadas = new ArrayList<>();
        List<String> nomesMortas = new ArrayList<>(), nomesTravadas = new ArrayList<>(), nomesAguardando = new ArrayList<>();
        List<String> bloqueadas = new ArrayList<>();
        int lado = parametros.lado();
        for (int x = 0; x < lado; x++) {
            for (int y = 0; y < lado; y++) {
                if (!pedido[x][y] || respondeu[x][y]) {
                    continue;
                }
                String nome = Mensagens.nomeCelula(x, y);
                switch (situacao(nome)) {
                    case NAO_EXISTE -> {
                        mortas.add(new int[]{x, y});
                        nomesMortas.add(nome);
                    }
                    case BLOQUEADA -> bloqueadas.add(nome);
                    case EXISTE -> {
                        if (ehPasso) {
                            nomesAguardando.add(nome);
                        } else {
                            travadas.add(new int[]{x, y});
                            nomesTravadas.add(nome);
                        }
                    }
                }
            }
        }
        int faltando = respostasEsperadas - respostasRecebidas;
        String diagnostico = etapa + ": " + faltando + " de " + respostasEsperadas + " células sem resposta (motivo: "
                + motivo + "). Mortas: " + listar(nomesMortas) + ". Travadas: " + listar(nomesTravadas)
                + ". Esperando vizinhas: " + listar(nomesAguardando) + ".";

        if (!bloqueadas.isEmpty()) {
            falhaPersistente(etapa + ": o JADE bloqueou o registro interno de " + listar(bloqueadas)
                    + " (defeito do JADE 4.6 quando um agente morre durante a própria criação); essas células não"
                    + " podem ser recriadas nesta execução. Feche e rode o programa de novo.", diagnostico, ehReinicio);
            return;
        }
        if (tentativas > MAX_TENTATIVAS) {
            falhaPersistente(etapa + " não concluiu após " + MAX_TENTATIVAS + " recuperações.", diagnostico, ehReinicio);
            return;
        }

        // Registrado antes de agir: se algo travar daqui em diante, o log mostra o que estava em curso.
        int recriar = mortas.size() + travadas.size();
        registrar(Nivel.RECUPERACAO, "Recuperação " + tentativas + " de " + MAX_TENTATIVAS + ". " + diagnostico
                + (ehReinicio
                        ? " Ação: recriar " + recriar + " célula(s) e repetir o Recomeçar."
                        : " Ação: recriar " + recriar + " célula(s), restaurar as células do passo ao estado de t = "
                                + t + " e refazer o passo."));

        List<String> naoRecriadas = new ArrayList<>();
        for (int[] c : mortas) {
            if (!recriar(c[0], c[1], ehPasso)) {
                naoRecriadas.add(Mensagens.nomeCelula(c[0], c[1]));
            }
        }
        for (int[] c : travadas) {
            String nome = Mensagens.nomeCelula(c[0], c[1]);
            if (!matar(nome) || !recriar(c[0], c[1], false)) {
                naoRecriadas.add(nome);
            }
        }
        if (!naoRecriadas.isEmpty()) {
            falhaPersistente(etapa + ": não foi possível recriar " + listar(naoRecriadas) + " (o JADE não concluiu a"
                    + " criação em " + PRAZO_JADE_MS + " ms).", diagnostico, ehReinicio);
            return;
        }

        totalRecuperacoes++;
        if (!ehReinicio) {
            recuperacoesNoPasso++;
            passosRecuperados.add(t + 1);
        }
        aguardandoRespostas = false;
        if (ehReinicio) {
            iniciarReinicio();
        } else {
            iniciarRestauracao();
        }
    }

    private boolean recriar(int x, int y, boolean comEstadoDoPasso) {
        return comEstadoDoPasso
                ? criarCelula(x, y, sPasso[x][y], iPasso[x][y], rPasso[x][y])
                : criarCelula(x, y, sAlvo[x][y], iAlvo[x][y], rAlvo[x][y]);
    }

    private void falhaPersistente(String causa, String diagnostico, boolean ehReinicio) {
        rodando = false;
        aguardandoRespostas = false;
        conversaAtual = null;
        tentativas = 0;
        if (ehReinicio) {
            reinicioIncompleto = true;
        } else {
            // Volta ao estado salvo; ao continuar, as células são restauradas antes de refazer o passo.
            s = Instantaneo.copiar(sPasso);
            i = Instantaneo.copiar(iPasso);
            r = Instantaneo.copiar(rPasso);
            restauracaoPendente = true;
        }
        registrar(Nivel.ERRO, "Falha persistente: " + causa + " " + diagnostico + " Simulação pausada no estado de t = "
                + t + ". Use Continuar para tentar de novo ou Recomeçar.");
    }

    private enum Situacao { EXISTE, NAO_EXISTE, BLOQUEADA }

    // Consultas e ações sobre uma célula rodam numa thread auxiliar com prazo: se o JADE tiver
    // bloqueado o registro dela, o coordenador fica sabendo em vez de travar junto.
    private Situacao situacao(String nome) {
        Future<Boolean> consulta = AUXILIAR_JADE.submit(() -> {
            try {
                getContainerController().getAgent(nome);
                return true;
            } catch (ControllerException e) {
                return false;
            }
        });
        try {
            return consulta.get(PRAZO_JADE_MS, TimeUnit.MILLISECONDS) ? Situacao.EXISTE : Situacao.NAO_EXISTE;
        } catch (TimeoutException e) {
            consulta.cancel(true);
            return Situacao.BLOQUEADA;
        } catch (ExecutionException e) {
            return Situacao.NAO_EXISTE;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Situacao.BLOQUEADA;
        }
    }

    private boolean matar(String nome) {
        Future<?> morte = AUXILIAR_JADE.submit(() -> {
            try {
                getContainerController().getAgent(nome).kill();
            } catch (ControllerException e) {
                // já não existe
            }
            return null;
        });
        try {
            morte.get(PRAZO_JADE_MS, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            morte.cancel(true);
            return false;
        } catch (ExecutionException e) {
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
        Situacao agora = situacao(nome);
        for (int espera = 0; espera < 30 && agora == Situacao.EXISTE; espera++) {
            dormir(100);
            agora = situacao(nome);
        }
        return agora == Situacao.NAO_EXISTE;
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String listar(List<String> nomes) {
        if (nomes.isEmpty()) {
            return "nenhuma";
        }
        List<String> mostrados = nomes.subList(0, Math.min(nomes.size(), MAX_NOMES_NO_REGISTRO));
        String texto = String.join(", ", mostrados);
        return nomes.size() > mostrados.size() ? texto + " e mais " + (nomes.size() - mostrados.size()) : texto;
    }

    // ---------------------------------------------------------------- registro e ouvintes

    private String descreverInicio(String rotulo) {
        return rotulo + ": lado=" + parametros.lado() + ", passos=" + parametros.passos() + ", limite de espera="
                + parametros.limiteMs() + " ms, máximo de " + MAX_TENTATIVAS + " recuperações seguidas.";
    }

    private void registrar(Nivel nivel, String texto) {
        (nivel == Nivel.INFO ? System.out : System.err).println(texto);
        for (OuvinteSimulacao ouvinte : ouvintes) {
            ouvinte.registro(nivel, texto);
        }
    }

    private void notificar(long duracaoMs) {
        Instantaneo instantaneo = Instantaneo.de(t, s, i, r, t == 0 ? 0 : mensagensPasso, duracaoMs,
                recuperacoesNoPasso);
        for (OuvinteSimulacao ouvinte : ouvintes) {
            ouvinte.passoConcluido(instantaneo);
        }
    }

    private void finalizar() {
        registrar(Nivel.INFO, "Simulação concluída em t = " + t + ". Execução recuperada: "
                + (totalRecuperacoes == 0 ? "não."
                        : "sim, " + totalRecuperacoes + " recuperação(ões) nos passos " + passosRecuperados
                                + ". Os resultados equivalem aos de uma execução sem falhas."));
        for (OuvinteSimulacao ouvinte : ouvintes) {
            ouvinte.simulacaoConcluida();
        }
    }
}
