import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * The "please wait" card shown while the app talks to the server, builds a
 * PDF or downloads an update: a small rounded white card with the message
 * and a thin teal bar.
 *
 * The bar shows real progress when the work can measure it: the code doing
 * the work calls DialogoProgreso.avanzar(done, total, detail) from its
 * background thread, and the bar fills up smoothly with "Imagen 3 de 8 · 38%"
 * underneath. Until the first call (or for work that can't be measured, like
 * a single login request) the teal stripe glides across instead.
 *
 * Same call as before - DialogoProgreso.mostrar(parent, message) returns the
 * dialog, the caller shows it and disposes it when the work is done. Callers
 * that never call avanzar keep the gliding bar.
 */
public class DialogoProgreso {

    private static final Color TEAL = new Color(0x00ACC1);
    private static final Color PISTA = new Color(0xE0F4F7);   //very light teal track
    private static final Color TEXTO = new Color(0x37474F);
    private static final Color TEXTO_SUAVE = new Color(0x78909C);
    private static final Color BORDE = new Color(0xDADFE3);
    private static final int ARCO = 16;

    /** The card on screen right now (they're modal, so there's only ever one). */
    private static volatile Tarjeta actual;

    public static JDialog mostrar(Component parent, String mensaje) {
        Window ventana = SwingUtilities.getWindowAncestor(parent);
        JDialog dialogo = new JDialog(ventana, Dialog.ModalityType.APPLICATION_MODAL);
        dialogo.setUndecorated(true);
        dialogo.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);

        //rounded corners need a see-through window; where the system can't do
        //that, the card is simply drawn square. macOS is left out on purpose: its
        //see-through windows don't reliably show the bar's frame-by-frame updates
        //(the bar froze or stayed empty there), so the Mac gets a plain square card
        boolean redondeado = !esMac() && soportaTransparencia(dialogo);
        if (redondeado) {
            dialogo.setBackground(new Color(0, 0, 0, 0));
        }

        Tarjeta tarjeta = new Tarjeta(dialogo, parent, mensaje, redondeado);
        dialogo.setContentPane(tarjeta);
        dialogo.pack();
        dialogo.setLocationRelativeTo(parent);

        actual = tarjeta;
        dialogo.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (actual == tarjeta) {
                    actual = null;
                }
            }
        });
        return dialogo;
    }

    /**
     * Reports how far along the current work is. Safe to call from any thread,
     * and does nothing when no loading card is open, so code that is also used
     * without a card (or from tests) can call it freely.
     *
     * @param hecho   how much is done (images, bytes, steps...)
     * @param total   how much there is in total; 0 or less leaves the bar gliding
     * @param detalle short text under the bar, e.g. "Imagen 3 de 8"; null for none
     */
    public static void avanzar(long hecho, long total, String detalle) {
        Tarjeta t = actual;
        if (t == null || total <= 0) {
            return;
        }
        double fraccion = Math.max(0, Math.min(1, hecho / (double) total));
        SwingUtilities.invokeLater(() -> t.mostrarAvance(fraccion, detalle));
    }

    /** Overload for counts, e.g. avanzar(3, 8, "Imagen 3 de 8"). */
    public static void avanzar(int hecho, int total, String detalle) {
        avanzar((long) hecho, (long) total, detalle);
    }

    private static boolean esMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    private static boolean soportaTransparencia(Window w) {
        try {
            GraphicsConfiguration gc = w.getGraphicsConfiguration();
            GraphicsDevice pantalla = gc != null ? gc.getDevice()
                    : GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
            return pantalla.isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        } catch (Exception e) {
            return false;
        }
    }

    /** The white card: message, bar, and (once there is progress) the detail line. */
    private static class Tarjeta extends JPanel {

        private final JDialog dialogo;
        private final Component parent;
        private final boolean redondeado;
        private final BarraCarga barra = new BarraCarga();
        private final JLabel detalle = new JLabel(" ");
        private final JLabel porcentaje = new JLabel(" ");
        private final JPanel filaDetalle = new JPanel(new BorderLayout(12, 0));

        Tarjeta(JDialog dialogo, Component parent, String mensaje, boolean redondeado) {
            super(new BorderLayout(0, 14));
            this.dialogo = dialogo;
            this.parent = parent;
            this.redondeado = redondeado;
            setOpaque(!redondeado); //square card: plain solid window, nothing see-through
            setBorder(BorderFactory.createEmptyBorder(22, 28, 22, 28));

            JLabel etiqueta = new JLabel(mensaje, SwingConstants.CENTER);
            etiqueta.setForeground(TEXTO);
            etiqueta.setFont(etiqueta.getFont().deriveFont(Font.PLAIN, etiqueta.getFont().getSize2D() + 1f));
            add(etiqueta, BorderLayout.NORTH);

            add(barra, BorderLayout.CENTER);

            Font chica = detalle.getFont().deriveFont(detalle.getFont().getSize2D() - 1f);
            detalle.setFont(chica);
            detalle.setForeground(TEXTO_SUAVE);
            porcentaje.setFont(chica.deriveFont(Font.BOLD));
            porcentaje.setForeground(TEAL);
            //opaque white like the bar, so updating the text never flashes through
            //the rounded window's transparent background
            for (JLabel l : new JLabel[]{detalle, porcentaje}) {
                l.setOpaque(true);
                l.setBackground(Color.WHITE);
            }
            filaDetalle.setOpaque(false);
            filaDetalle.add(detalle, BorderLayout.CENTER);
            filaDetalle.add(porcentaje, BorderLayout.EAST);
            filaDetalle.setVisible(false); //only once there is real progress to show
            add(filaDetalle, BorderLayout.SOUTH);
        }

        void mostrarAvance(double fraccion, String texto) {
            if (!dialogo.isDisplayable()) {
                return; //work finished and the card is already closed
            }
            barra.setFraccion(fraccion);
            detalle.setText(texto != null ? texto : " ");
            porcentaje.setText(Math.round(fraccion * 100) + "%");
            if (!filaDetalle.isVisible()) {
                filaDetalle.setVisible(true);
                dialogo.pack();
                dialogo.setLocationRelativeTo(parent);
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int arco = redondeado ? ARCO : 0;
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arco, arco));
            g2.setColor(BORDE);
            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1, getHeight() - 1, arco, arco));
            g2.dispose();
        }
    }

    /**
     * A thin rounded bar. With no progress known, a teal segment glides across,
     * speeding up and slowing down smoothly. Once a fraction is set it fills
     * from the left instead, easing toward each new value so it never jumps.
     * It only animates while it is on screen, so a closed dialog leaves no
     * timer running.
     */
    private static class BarraCarga extends JComponent {

        private static final int ALTO = 6;
        private static final int CICLO_MS = 1400;

        private final Timer animacion = new Timer(16, e -> repaint()); //~60 fps
        private long inicio;
        private double objetivo = -1;  //-1 = unknown, glide
        private double mostrado = 0;   //what is drawn, catching up with objetivo

        BarraCarga() {
            setPreferredSize(new Dimension(260, ALTO));
            //opaque, painting the card's white behind itself: each animation frame then
            //redraws only this strip, with no see-through gap that could flash dark
            //on the rounded (transparent) window
            setOpaque(true);
        }

        void setFraccion(double fraccion) {
            if (fraccion == 0) {
                //a new phase starting from zero (e.g. PDF done, now uploading)
                objetivo = 0;
                mostrado = 0;
            } else {
                objetivo = Math.max(objetivo, fraccion); //otherwise never visibly go backwards
            }
        }

        @Override
        public void addNotify() {
            super.addNotify();
            inicio = System.currentTimeMillis();
            animacion.start();
        }

        @Override
        public void removeNotify() {
            animacion.stop();
            super.removeNotify();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int ancho = getWidth();
            float y = (getHeight() - ALTO) / 2f;
            RoundRectangle2D pista = new RoundRectangle2D.Float(0, y, ancho, ALTO, ALTO, ALTO);

            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, ancho, getHeight());
            g2.setColor(PISTA);
            g2.fill(pista);
            g2.setColor(TEAL);

            if (objetivo >= 0) {
                //ease toward the target: quick at first, gentle at the end
                mostrado += (objetivo - mostrado) * 0.18;
                if (Math.abs(objetivo - mostrado) < 0.002) {
                    mostrado = objetivo;
                }
                float lleno = (float) (ancho * mostrado);
                if (lleno > 0) {
                    g2.fill(new RoundRectangle2D.Float(0, y, Math.max(lleno, ALTO), ALTO, ALTO, ALTO));
                }
            } else {
                //t goes 0..1 each cycle; ease in-out so the segment glides instead of bouncing
                double t = ((System.currentTimeMillis() - inicio) % CICLO_MS) / (double) CICLO_MS;
                double suave = t < 0.5 ? 2 * t * t : 1 - Math.pow(-2 * t + 2, 2) / 2;

                float largo = ancho * 0.35f;
                float x = (float) (-largo + suave * (ancho + largo));

                g2.clip(pista); //the segment enters and leaves through the rounded ends
                g2.fill(new RoundRectangle2D.Float(x, y, largo, ALTO, ALTO, ALTO));
            }
            g2.dispose();
        }
    }
}
