import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.file.Files;
import java.util.Map;

/**
 * Muestra las páginas de un documento del paciente, una a la vez, ajustadas
 * a la ventana. Las flechas del teclado pasan de página. Un PDF del
 * laboratorio se abre con el lector de PDF de la computadora.
 */
public class VisorDocumento extends JDialog {

    private final DocumentoPaciente doc;
    private final Map<String, byte[]> archivos;
    private final JLabel indicador = new JLabel("", SwingConstants.CENTER);
    private final JButton anterior = new JButton("◀ Anterior");
    private final JButton siguiente = new JButton("Siguiente ▶");
    private final JPanel contenido = new JPanel(new BorderLayout());
    private int pagina = 0;

    public static void mostrar(Component padre, DocumentoPaciente doc, Map<String, byte[]> archivos) {
        new VisorDocumento(SwingUtilities.getWindowAncestor(padre), doc, archivos).setVisible(true);
    }

    private VisorDocumento(Window padre, DocumentoPaciente doc, Map<String, byte[]> archivos) {
        super(padre, doc.titulo, ModalityType.APPLICATION_MODAL);
        this.doc = doc;
        this.archivos = archivos;

        JPanel barra = new JPanel(new BorderLayout());
        barra.setBorder(new EmptyBorder(8, 8, 8, 8));
        JPanel flechas = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        flechas.add(anterior);
        flechas.add(indicador);
        flechas.add(siguiente);
        barra.add(flechas, BorderLayout.CENTER);
        anterior.addActionListener(e -> irA(pagina - 1));
        siguiente.addActionListener(e -> irA(pagina + 1));

        JPanel raiz = new JPanel(new BorderLayout());
        raiz.add(contenido, BorderLayout.CENTER);
        raiz.add(barra, BorderLayout.SOUTH);
        setContentPane(raiz);

        raiz.registerKeyboardAction(e -> irA(pagina - 1), KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        raiz.registerKeyboardAction(e -> irA(pagina + 1), KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        raiz.registerKeyboardAction(e -> dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        Rectangle pantalla = GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
        setSize(Math.min(900, pantalla.width - 80), pantalla.height - 80);
        setLocationRelativeTo(padre);
        irA(0);
    }

    private void irA(int nueva) {
        if (doc.archivos.isEmpty() || nueva < 0 || nueva >= doc.archivos.size()) {
            return;
        }
        pagina = nueva;
        indicador.setText("Página " + (pagina + 1) + " de " + doc.archivos.size());
        anterior.setEnabled(pagina > 0);
        siguiente.setEnabled(pagina < doc.archivos.size() - 1);

        DocumentoPaciente.Archivo a = doc.archivos.get(pagina);
        byte[] bytes = archivos.get(a.storagePath);
        contenido.removeAll();
        if (bytes == null) {
            contenido.add(aviso("No se pudo descargar esta página."), BorderLayout.CENTER);
        } else if (a.esPdf()) {
            contenido.add(panelPdf(bytes), BorderLayout.CENTER);
        } else {
            try {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                contenido.add(img == null ? aviso("Esta imagen no se pudo leer.") : new ImagenAjustada(img), BorderLayout.CENTER);
            } catch (Exception e) {
                contenido.add(aviso("Esta imagen no se pudo leer."), BorderLayout.CENTER);
            }
        }
        contenido.revalidate();
        contenido.repaint();
    }

    private JComponent panelPdf(byte[] bytes) {
        JPanel p = new JPanel(new GridBagLayout());
        JPanel caja = new JPanel(new GridLayout(0, 1, 0, 10));
        caja.add(new JLabel("Este archivo es un PDF del laboratorio.", SwingConstants.CENTER));
        JButton abrir = new JButton("Abrir PDF");
        abrir.addActionListener(e -> {
            try {
                File temporal = Files.createTempFile("documento_", ".pdf").toFile();
                temporal.deleteOnExit();
                Files.write(temporal.toPath(), bytes);
                Desktop.getDesktop().open(temporal);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "No se pudo abrir el PDF: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        caja.add(abrir);
        p.add(caja);
        return p;
    }

    private static JComponent aviso(String texto) {
        return new JLabel(texto, SwingConstants.CENTER);
    }

    /** Dibuja la imagen lo más grande posible dentro del panel, sin deformarla. */
    private static class ImagenAjustada extends JComponent {
        private final BufferedImage img;

        ImagenAjustada(BufferedImage img) {
            this.img = img;
            setOpaque(true);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setColor(new Color(0x2B2F33));
            g2.fillRect(0, 0, getWidth(), getHeight());
            double escala = Math.min((getWidth() - 16) / (double) img.getWidth(), (getHeight() - 16) / (double) img.getHeight());
            int w = Math.max(1, (int) (img.getWidth() * escala));
            int h = Math.max(1, (int) (img.getHeight() * escala));
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.drawImage(img, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
            g2.dispose();
        }
    }
}
