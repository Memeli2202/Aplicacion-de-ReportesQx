import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * La ventana principal de una secretaria en el escritorio. No tiene el
 * formulario de reportes: solo los expedientes de los pacientes (buscar un
 * paciente, ver sus documentos, borrar documentos y generar el PDF).
 *
 * Lo que puede ver y hacer lo decide la base de datos (RLS), no esta
 * ventana: solo los documentos de los doctores que atiende (tabla
 * secretaria_doctor) y los que ella subió, y nunca los reportes.
 */
public class VentanaSecretaria extends JFrame {

    private static final Color TEAL = new Color(0x00ACC1);
    private static final Color GRIS = new Color(0x616E7C);

    /**
     * Abre la ventana que corresponde a la cuenta: el formulario de reportes
     * para doctores y admins, esta ventana para una secretaria. La usan Main
     * (al iniciar) y ReportBuilder (al volver a iniciar sesión).
     */
    public static void abrirVentanaPrincipal(SesionSupabase sesion) {
        if (sesion.esSecretaria()) {
            new VentanaSecretaria(sesion);
        } else {
            new ReportBuilder(sesion);
        }
    }

    private VentanaSecretaria(SesionSupabase sesion) {
        super("Doctor Helper · Expedientes");

        JPanel cabecera = new JPanel(new BorderLayout());
        cabecera.setBorder(new EmptyBorder(10, 14, 6, 12));
        String nombre = sesion.nombre == null || sesion.nombre.isBlank() ? sesion.email : sesion.nombre;
        JLabel quien = new JLabel("<html><b style='font-size:115%'>Expedientes de pacientes</b><br>"
                + "<span style='color:#616E7C'>" + PanelExpediente.html(nombre) + " · Secretaria</span></html>");
        cabecera.add(quien, BorderLayout.WEST);

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        JButton cerrarSesion = boton("Cerrar sesión", GRIS);
        JButton salir = boton("Salir", new Color(0xC62828));
        cerrarSesion.addActionListener(e -> cerrarSesion());
        salir.addActionListener(e -> salir());
        botones.add(cerrarSesion);
        botones.add(salir);
        cabecera.add(botones, BorderLayout.EAST);

        PanelExpediente panel = new PanelExpediente(sesion, null);

        JPanel cuerpo = new JPanel(new BorderLayout());
        cuerpo.add(new JSeparator(), BorderLayout.NORTH);
        cuerpo.add(panel, BorderLayout.CENTER);

        JPanel contenido = new JPanel(new BorderLayout());
        contenido.add(cabecera, BorderLayout.NORTH);
        contenido.add(cuerpo, BorderLayout.CENTER);
        setContentPane(contenido);

        //la X hace lo mismo que en el formulario del doctor: pregunta y cierra sesión
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cerrarSesion();
            }
        });

        setSize(1180, 760);
        setMinimumSize(new Dimension(900, 560));
        setLocationRelativeTo(null);
        setVisible(true);
        panel.enfocarBusqueda();

        VersionChecker.verificarActualizacion(this);
    }

    private static JButton boton(String texto, Color color) {
        JButton b = new BotonColoreado();
        b.setText(texto);
        b.setBackground(color);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setMargin(new Insets(6, 12, 6, 12));
        return b;
    }

    private void cerrarSesion() {
        if (JOptionPane.showConfirmDialog(this, "¿Desea cerrar sesión?", "Cerrar sesión",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        SupabaseAuthClient.cerrarSesion();
        dispose();
        SesionSupabase nueva = LogInForm.mostrar(null);
        if (nueva != null) {
            abrirVentanaPrincipal(nueva);
        } else {
            System.exit(0);
        }
    }

    private void salir() {
        if (JOptionPane.showConfirmDialog(this, "¿Desea cerrar sesión y salir?", "Salir",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        SupabaseAuthClient.cerrarSesion();
        dispose();
        System.exit(0);
    }
}
