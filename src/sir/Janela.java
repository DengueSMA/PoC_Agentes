package sir;

import jade.wrapper.AgentController;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class Janela extends JFrame implements OuvinteSimulacao {
    private static final Color COR_S = new Color(44, 160, 44);
    private static final Color COR_I = new Color(214, 39, 40);
    private static final Color COR_R = new Color(31, 119, 180);
    private static final double ESCALA_I = 0.75;

    private final Parametros parametros;
    // Três linhas reservadas desde o início: a terceira mostra se a execução foi recuperada.
    private final JLabel status = new JLabel("<html>Criando agentes...<br>&nbsp;<br>&nbsp;</html>");
    private final JButton botaoIniciar = new JButton("Iniciar");
    private final JButton botaoRecomecar = new JButton("Recomeçar");
    private final Mapa mapaTodos = new Mapa("S, I e R juntos", true, Janela::misturar);
    private final Mapa mapaS = new Mapa("Suscetíveis (s)", false, (inst, x, y) -> gradiente(COR_S, inst.s()[x][y]));
    private final Mapa mapaI = new Mapa("Infectados (i)", false, (inst, x, y) -> gradiente(COR_I, inst.i()[x][y] / ESCALA_I));
    private final Mapa mapaR = new Mapa("Recuperados (r)", false, (inst, x, y) -> gradiente(COR_R, inst.r()[x][y]));
    private final Grafico grafico = new Grafico();
    private boolean rodando = false;
    private int recuperacoes = 0; // desde o início ou o último Recomeçar
    private Supplier<Path> pastaDeSaida = () -> Path.of("saida");

    /** Para a janela mostrar em que pasta a execução atual está sendo gravada. */
    public void mostrarPastaDeSaida(Supplier<Path> pasta) {
        this.pastaDeSaida = pasta;
    }

    private String pastaAtual() {
        return escapar(pastaDeSaida.get().toString().replace('\\', '/'));
    }

    public Janela(Parametros parametros) {
        super("Simulador SIR celular - agentes JADE");
        this.parametros = parametros;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        JPanel botoes = new JPanel(new FlowLayout(FlowLayout.LEFT));
        botaoIniciar.setEnabled(false);
        botaoRecomecar.setEnabled(false);
        botoes.add(botaoIniciar);
        botoes.add(botaoRecomecar);
        status.setFont(status.getFont().deriveFont(Font.PLAIN, 14f));
        status.setBorder(BorderFactory.createEmptyBorder(0, 10, 4, 10));
        JPanel topo = new JPanel(new BorderLayout());
        topo.add(botoes, BorderLayout.NORTH);
        topo.add(status, BorderLayout.SOUTH);
        add(topo, BorderLayout.NORTH);

        mapaTodos.setPreferredSize(new Dimension(520, 540));
        JPanel separados = new JPanel(new GridLayout(3, 1, 0, 4));
        for (Mapa mapa : new Mapa[]{mapaS, mapaI, mapaR}) {
            mapa.setPreferredSize(new Dimension(190, 178));
            separados.add(mapa);
        }
        JPanel mapas = new JPanel(new BorderLayout(8, 0));
        mapas.add(mapaTodos, BorderLayout.CENTER);
        mapas.add(separados, BorderLayout.EAST);
        add(mapas, BorderLayout.CENTER);
        add(grafico, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(null);
    }

    public void conectar(AgentController coordenador) {
        botaoIniciar.addActionListener(e -> {
            enviar(coordenador, CoordenadorAgent.COMANDO_ALTERNAR);
            rodando = !rodando;
            botaoIniciar.setText(rodando ? "Pausar" : "Continuar");
        });
        botaoRecomecar.addActionListener(e -> {
            enviar(coordenador, CoordenadorAgent.COMANDO_RECOMECAR);
            rodando = false;
            botaoIniciar.setEnabled(false);
            botaoRecomecar.setEnabled(false);
            status.setText("<html>Recomeçando: as células estão voltando ao estado inicial...<br>&nbsp;<br>&nbsp;</html>");
        });
    }

    private static void enviar(AgentController coordenador, String comando) {
        try {
            coordenador.putO2AObject(comando, AgentController.ASYNC);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    @Override
    public void passoConcluido(Instantaneo inst) {
        SwingUtilities.invokeLater(() -> {
            if (inst.t() == 0) {
                grafico.limpar();
                rodando = false;
                botaoIniciar.setText("Iniciar");
                recuperacoes = 0;
            }
            recuperacoes += inst.recuperacoes();
            for (Mapa mapa : new Mapa[]{mapaTodos, mapaS, mapaI, mapaR}) {
                mapa.instantaneo = inst;
            }
            grafico.adicionar(inst);
            int celulas = inst.lado() * inst.lado();
            String recuperada = recuperacoes == 0
                    ? "<br><font color='#777777'>Saída em " + pastaAtual() + "</font>"
                    : String.format("<br><font color='#b35c00'><b>Execução recuperada %d vez(es)</b>"
                            + " &nbsp; detalhes em %s/execucao.log</font>", recuperacoes, pastaAtual());
            status.setText(String.format("<html><b>t = %d / %d</b> &nbsp;&nbsp; S = %.1f%% &nbsp; I = %.1f%% &nbsp; R = %.1f%%"
                            + "<br>células com infectados: %d &nbsp;&nbsp; mensagens no passo: %d (%d ms)%s</html>",
                    inst.t(), parametros.passos(), 100 * inst.totalS() / celulas, 100 * inst.totalI() / celulas,
                    100 * inst.totalR() / celulas, inst.celulasInfectadas(), inst.mensagens(), inst.duracaoMs(),
                    recuperada));
            botaoIniciar.setEnabled(true);
            botaoRecomecar.setEnabled(true);
            repaint();
        });
    }

    @Override
    public void registro(Nivel nivel, String texto) {
        if (nivel == Nivel.INFO) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            String cor = nivel == Nivel.ERRO ? "#c62828" : "#b35c00";
            String rotulo = nivel == Nivel.ERRO ? "Falha" : "Recuperando";
            status.setText("<html><font color='" + cor + "'><b>" + rotulo + ":</b> " + escapar(resumir(texto))
                    + "</font><br>Detalhes em " + pastaAtual() + "/execucao.log<br>&nbsp;</html>");
            if (nivel == Nivel.ERRO) {
                rodando = false;
                botaoIniciar.setText("Continuar");
                botaoIniciar.setEnabled(true);
                botaoRecomecar.setEnabled(true);
            }
        });
    }

    private static String resumir(String texto) {
        return texto.length() <= 160 ? texto : texto.substring(0, 157) + "...";
    }

    private static String escapar(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    @Override
    public void simulacaoConcluida() {
        SwingUtilities.invokeLater(() -> {
            rodando = false;
            botaoIniciar.setEnabled(false);
            botaoIniciar.setText("Concluída");
        });
    }

    private static Color misturar(Instantaneo inst, int x, int y) {
        double s = inst.s()[x][y], i = inst.i()[x][y], r = inst.r()[x][y];
        double total = Math.max(1e-12, s + i + r);
        return new Color(
                limitar((s * COR_S.getRed() + i * COR_I.getRed() + r * COR_R.getRed()) / total),
                limitar((s * COR_S.getGreen() + i * COR_I.getGreen() + r * COR_R.getGreen()) / total),
                limitar((s * COR_S.getBlue() + i * COR_I.getBlue() + r * COR_R.getBlue()) / total));
    }

    private static Color gradiente(Color cor, double fracao) {
        double f = Math.min(1.0, Math.max(0.0, fracao));
        return new Color(
                limitar(255 + f * (cor.getRed() - 255)),
                limitar(255 + f * (cor.getGreen() - 255)),
                limitar(255 + f * (cor.getBlue() - 255)));
    }

    private static int limitar(double valor) {
        return (int) Math.max(0, Math.min(255, Math.round(valor)));
    }

    private interface Colorir {
        Color cor(Instantaneo inst, int x, int y);
    }

    private static class Mapa extends JPanel {
        private final String titulo;
        private final boolean legenda;
        private final Colorir colorir;
        private Instantaneo instantaneo;

        Mapa(String titulo, boolean legenda, Colorir colorir) {
            this.titulo = titulo;
            this.legenda = legenda;
            this.colorir = colorir;
            setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            g.setColor(Color.DARK_GRAY);
            g.drawString(titulo, 8, 16);
            if (legenda) {
                int x = 140;
                Color[] cores = {COR_S, COR_I, COR_R};
                String[] nomes = {"S", "I", "R"};
                for (int k = 0; k < 3; k++) {
                    g.setColor(cores[k]);
                    g.fillRect(x, 6, 12, 12);
                    g.setColor(Color.DARK_GRAY);
                    g.drawString(nomes[k], x + 16, 16);
                    x += 40;
                }
            }
            if (instantaneo == null) {
                return;
            }
            int lado = instantaneo.lado();
            int tamanho = Math.max(1, Math.min(getWidth() - 16, getHeight() - 32) / lado);
            for (int x = 0; x < lado; x++) {
                for (int y = 0; y < lado; y++) {
                    g.setColor(colorir.cor(instantaneo, x, y));
                    g.fillRect(8 + y * tamanho, 24 + x * tamanho, tamanho, tamanho);
                }
            }
            g.setColor(Color.LIGHT_GRAY);
            g.drawRect(8, 24, lado * tamanho, lado * tamanho);
        }
    }

    private class Grafico extends JPanel {
        private final List<double[]> pontos = new ArrayList<>();

        Grafico() {
            setPreferredSize(new Dimension(720, 240));
        }

        void limpar() {
            pontos.clear();
        }

        void adicionar(Instantaneo inst) {
            int celulas = inst.lado() * inst.lado();
            pontos.add(new double[]{inst.t(), 100 * inst.totalS() / celulas,
                    100 * inst.totalI() / celulas, 100 * inst.totalR() / celulas});
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int esq = 55, dir = 150, topo = 22, base = 42;
            int largura = getWidth() - esq - dir, altura = getHeight() - topo - base;
            int passos = Math.max(1, parametros.passos());

            g2.setFont(g2.getFont().deriveFont(11f));
            for (int pct = 0; pct <= 100; pct += 25) {
                int y = topo + altura - pct * altura / 100;
                g2.setColor(new Color(235, 235, 235));
                g2.drawLine(esq, y, esq + largura, y);
                g2.setColor(Color.GRAY);
                g2.drawString(pct + "%", esq - 38, y + 4);
            }
            int escala = escalaDoEixo(passos);
            for (int t = 0; t <= passos; t += escala) {
                int x = esq + t * largura / passos;
                g2.setColor(Color.GRAY);
                g2.drawLine(x, topo + altura, x, topo + altura + 4);
                g2.drawString(String.valueOf(t), x - 6, topo + altura + 17);
            }
            g2.setColor(Color.LIGHT_GRAY);
            g2.drawRect(esq, topo, largura, altura);
            g2.setColor(Color.DARK_GRAY);
            g2.drawString("passo t", esq + largura / 2 - 20, getHeight() - 6);

            Color[] cores = {COR_S, COR_I, COR_R};
            String[] nomes = {"Suscetíveis", "Infectados", "Recuperados"};
            g2.setStroke(new BasicStroke(2f));
            for (int serie = 0; serie < 3; serie++) {
                g2.setColor(cores[serie]);
                for (int k = 1; k < pontos.size(); k++) {
                    double[] a = pontos.get(k - 1), b = pontos.get(k);
                    g2.drawLine(xDe(a[0], esq, largura, passos), yDe(a[serie + 1], topo, altura),
                            xDe(b[0], esq, largura, passos), yDe(b[serie + 1], topo, altura));
                }
            }
            if (pontos.isEmpty()) {
                return;
            }

            double[] atual = pontos.get(pontos.size() - 1);
            int xAtual = xDe(atual[0], esq, largura, passos);
            g2.setColor(Color.DARK_GRAY);
            g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4f, 4f}, 0f));
            g2.drawLine(xAtual, topo, xAtual, topo + altura);
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 12f));
            g2.drawString("t = " + (int) atual[0], Math.min(xAtual + 4, esq + largura - 40), topo - 6);
            g2.setFont(g2.getFont().deriveFont(Font.PLAIN, 12f));
            for (int serie = 0; serie < 3; serie++) {
                int y = yDe(atual[serie + 1], topo, altura);
                g2.setColor(cores[serie]);
                g2.fillOval(xAtual - 4, y - 4, 8, 8);
                g2.drawString(String.format("%s: %.1f%%", nomes[serie], atual[serie + 1]),
                        esq + largura + 12, topo + 20 + serie * 20);
            }
        }

        private int xDe(double t, int esq, int largura, int passos) {
            return esq + (int) Math.round(t / passos * largura);
        }

        private int yDe(double pct, int topo, int altura) {
            return topo + altura - (int) Math.round(pct / 100 * altura);
        }

        private int escalaDoEixo(int passos) {
            for (int escala : new int[]{1, 2, 5, 10, 20, 25, 50, 100, 200, 500}) {
                if (passos / escala <= 12) {
                    return escala;
                }
            }
            return 1000;
        }
    }
}
