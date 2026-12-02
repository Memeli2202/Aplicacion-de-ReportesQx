import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;

/**
 * La ventana "Expediente del paciente" que abre el doctor desde el botón
 * "Expedientes" (AccesoExpediente). Todo el contenido está en
 * PanelExpediente, que la secretaria usa como su ventana principal
 * (VentanaSecretaria).
 */
public class DialogoExpediente extends JDialog {

    /**
     * @param inicial      paciente para abrir directamente (el del reporte abierto), o null
     * @param abrirReporte se llama con el id de un reporte para abrirlo en el formulario
     */
    public static void mostrar(Component padre, SesionSupabase sesion, Paciente inicial, Consumer<String> abrirReporte) {
        DialogoExpediente d = new DialogoExpediente(SwingUtilities.getWindowAncestor(padre), sesion, inicial, abrirReporte);
        d.setVisible(true);
    }

    private DialogoExpediente(Window padre, SesionSupabase sesion, Paciente inicial, Consumer<String> abrirReporte) {
        super(padre, "Expediente del paciente", ModalityType.APPLICATION_MODAL);
        PanelExpediente panel = new PanelExpediente(sesion, abrirReporte);
        if (inicial != null) {
            panel.abrirPaciente(inicial);
        }
        setContentPane(panel);

        getRootPane().registerKeyboardAction(e -> dispose(),
                KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        setSize(1080, 700);
        setLocationRelativeTo(padre);
    }
}
