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
import java.util.ArrayList;
import java.util.List;

public class Janela extends JFrame implements OuvinteSimulacao {
    private static final Color COR_S = new Color(31, 119, 180);
    private static final Color COR_I = new Color(214, 39, 40);
    private static final Color COR_R = new Color(44, 160, 44);
    private static final double ESCALA_I = 0.75;

    private final Parametros parametros;
    private final JLabel status = new JLabel("Criando agentes...");
    private final JButton botao = new JButton("Iniciar");
    private final Mapa mapaS = new Mapa("Suscetíveis (s)", COR_S, 1.0);
    private final Mapa mapaI = new Mapa("Infectados (i)", COR_I, ESCALA_I);
    private final Mapa mapaR = new Mapa("Recuperados (r)", COR_R, 1.0);
    private final Grafico grafico = new Grafico();
    private boolean rodando = false;

    public Janela(Parametros parametros) {
        super("Simulador SIR celular - agentes JADE");
        this.parametros = parametros;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout(8, 8));

        JPanel topo = new JPanel(new FlowLayout(FlowLayout.LEFT));
        botao.setEnabled(false);
        topo.add(botao);
        status.setFont(status.getFont().deriveFont(Font.PLAIN, 14f));
        topo.add(status);
        add(topo, BorderLayout.NORTH);

        JPanel mapas = new JPanel(new GridLayout(1, 3, 8, 0));
        mapas.add(mapaS);
        mapas.add(mapaI);
        mapas.add(mapaR);
        add(mapas, BorderLayout.CENTER);
        add(grafico, BorderLayout.SOUTH);

        pack();
        setLocationRelativeTo(null);
    }

    public void conectar(AgentController coordenador) {
        botao.addActionListener(e -> {
            try {
                coordenador.putO2AObject(CoordenadorAgent.COMANDO_ALTERNAR, AgentController.ASYNC);
                rodando = !rodando;
                botao.setText(rodando ? "Pausar" : "Continuar");
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        });
    }

    @Override
    public void passoConcluido(Instantaneo inst) {
        SwingUtilities.invokeLater(() -> {
            mapaS.valores = inst.s();
            mapaI.valores = inst.i();
            mapaR.valores = inst.r();
            grafico.adicionar(inst);
            int celulas = inst.lado() * inst.lado();
            status.setText(String.format("t = %d / %d    S = %.1f%%   I = %.1f%%   R = %.1f%%    "
                            + "células com infectados: %d    mensagens no passo: %d (%d ms)",
                    inst.t(), parametros.passos(), 100 * inst.totalS() / celulas, 100 * inst.totalI() / celulas,
                    100 * inst.totalR() / celulas, inst.celulasInfectadas(), inst.mensagens(), inst.duracaoMs()));
            botao.setEnabled(true);
            repaint();
        });
    }

    @Override
    public void simulacaoConcluida() {
        SwingUtilities.invokeLater(() -> {
            botao.setEnabled(false);
            botao.setText("Concluída");
        });
    }

    private static class Mapa extends JPanel {
        private final String titulo;
        private final Color cor;
        private final double escala;
        private double[][] valores;

        Mapa(String titulo, Color cor, double escala) {
            this.titulo = titulo;
            this.cor = cor;
            this.escala = escala;
            setPreferredSize(new Dimension(320, 340));
            setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            g.setColor(Color.DARK_GRAY);
            g.drawString(titulo, 8, 16);
            if (valores == null) {
                return;
            }
            int lado = valores.length;
            int tamanho = Math.max(1, Math.min(getWidth() - 16, getHeight() - 32) / lado);
            for (int x = 0; x < lado; x++) {
                for (int y = 0; y < lado; y++) {
                    double f = Math.min(1.0, Math.max(0.0, valores[x][y] / escala));
                    g.setColor(new Color(
                            (int) (255 + f * (cor.getRed() - 255)),
                            (int) (255 + f * (cor.getGreen() - 255)),
                            (int) (255 + f * (cor.getBlue() - 255))));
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
            setPreferredSize(new Dimension(980, 200));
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
            int esq = 50, dir = 20, topo = 15, base = 30;
            int largura = getWidth() - esq - dir, altura = getHeight() - topo - base;
            g2.setColor(Color.LIGHT_GRAY);
            g2.drawRect(esq, topo, largura, altura);
            g2.setColor(Color.DARK_GRAY);
            g2.drawString("100%", 10, topo + 5);
            g2.drawString("0%", 25, topo + altura);
            g2.drawString("passo t (0 a " + parametros.passos() + ")", esq + largura / 2 - 50, getHeight() - 8);
            Color[] cores = {COR_S, COR_I, COR_R};
            String[] nomes = {"S", "I", "R"};
            g2.setStroke(new BasicStroke(2f));
            for (int serie = 0; serie < 3; serie++) {
                g2.setColor(cores[serie]);
                g2.drawString(nomes[serie], esq + largura - 60 + serie * 20, topo + 15);
                for (int k = 1; k < pontos.size(); k++) {
                    double[] a = pontos.get(k - 1), b = pontos.get(k);
                    g2.drawLine(
                            esq + (int) (a[0] / parametros.passos() * largura), topo + altura - (int) (a[serie + 1] / 100 * altura),
                            esq + (int) (b[0] / parametros.passos() * largura), topo + altura - (int) (b[serie + 1] / 100 * altura));
                }
            }
        }
    }
}
