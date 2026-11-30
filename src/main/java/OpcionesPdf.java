import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Antes de generar el PDF del expediente: qué documentos incluir (todos
 * marcados), si incluir la lista de reportes y, para un admin, con qué
 * membrete imprimir. Un doctor siempre imprime con el suyo.
 */
public class OpcionesPdf {

    public final List<DocumentoPaciente> documentos;
    public final boolean incluirReportes;
    public final String doctorMarca;

    private OpcionesPdf(List<DocumentoPaciente> documentos, boolean incluirReportes, String doctorMarca) {
        this.documentos = documentos;
        this.incluirReportes = incluirReportes;
        this.doctorMarca = doctorMarca;
    }

    /** Devuelve null si canceló. */
    public static OpcionesPdf preguntar(Component padre, SesionSupabase sesion, List<DocumentoPaciente> docs, boolean hayReportes) {
        DateTimeFormatter dmy = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBorder(new EmptyBorder(4, 4, 4, 4));

        JPanel casillas = new JPanel();
        casillas.setLayout(new BoxLayout(casillas, BoxLayout.Y_AXIS));
        List<JCheckBox> marcas = new ArrayList<>();
        for (DocumentoPaciente d : docs) {
            String texto = d.titulo + "  —  " + d.resumenArchivos()
                    + (d.fechaEstudio != null ? ", estudio del " + d.fechaEstudio.format(dmy) : "");
            JCheckBox c = new JCheckBox(texto, true);
            marcas.add(c);
            casillas.add(c);
        }
        if (docs.isEmpty()) {
            casillas.add(new JLabel("Este paciente no tiene documentos; el PDF tendrá solo sus datos."));
        }
        JScrollPane scroll = new JScrollPane(casillas);
        scroll.setPreferredSize(new Dimension(520, Math.min(300, 30 + 26 * Math.max(1, docs.size()))));

        JPanel arriba = new JPanel(new BorderLayout());
        arriba.add(new JLabel("Documentos a incluir:"), BorderLayout.WEST);
        if (!docs.isEmpty()) {
            JPanel atajos = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
            JButton todos = new JButton("Todos");
            JButton ninguno = new JButton("Ninguno");
            todos.addActionListener(e -> marcas.forEach(c -> c.setSelected(true)));
            ninguno.addActionListener(e -> marcas.forEach(c -> c.setSelected(false)));
            atajos.add(todos);
            atajos.add(ninguno);
            arriba.add(atajos, BorderLayout.EAST);
        }
        panel.add(arriba, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);

        JPanel abajo = new JPanel(new GridLayout(0, 1, 0, 6));
        JCheckBox reportes = new JCheckBox("Incluir la lista de reportes quirúrgicos", hayReportes);
        reportes.setEnabled(hayReportes);
        abajo.add(reportes);

        JComboBox<Object> combo = null;
        if (sesion.esAdmin()) {
            combo = new JComboBox<>();
            combo.addItem("Mi membrete");
            final JComboBox<Object> c = combo;
            new SwingWorker<List<ActivosAppClient.OpcionMarca>, Void>() {
                @Override
                protected List<ActivosAppClient.OpcionMarca> doInBackground() throws Exception {
                    return ActivosAppClient.listarMarcas(sesion);
                }

                @Override
                protected void done() {
                    try {
                        get().forEach(c::addItem);
                    } catch (Exception ignored) {
                    }
                }
            }.execute();
            JPanel fila = new JPanel(new BorderLayout(8, 0));
            fila.add(new JLabel("Membrete:"), BorderLayout.WEST);
            fila.add(combo, BorderLayout.CENTER);
            abajo.add(fila);
        }
        panel.add(abajo, BorderLayout.SOUTH);

        int r = JOptionPane.showOptionDialog(padre, panel, "PDF del expediente", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new Object[]{"Generar PDF", "Cancelar"}, "Generar PDF");
        if (r != 0) {
            return null;
        }

        List<DocumentoPaciente> elegidos = new ArrayList<>();
        for (int i = 0; i < docs.size(); i++) {
            if (marcas.get(i).isSelected()) elegidos.add(docs.get(i));
        }
        String doctor = sesion.userId;
        if (combo != null && combo.getSelectedItem() instanceof ActivosAppClient.OpcionMarca opcion) {
            doctor = opcion.doctorId;
        }
        return new OpcionesPdf(elegidos, reportes.isSelected(), doctor);
    }
}
