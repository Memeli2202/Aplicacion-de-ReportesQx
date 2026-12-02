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
 *
 * Una secretaria no tiene membrete propio: elige el de uno de sus doctores
 * (ya viene elegido el doctor de la mayoría de los documentos). No ve la
 * opción de reportes, porque no tiene acceso a ellos.
 */
public class OpcionesPdf {

    public final List<DocumentoPaciente> documentos;
    public final boolean incluirReportes;
    public final String doctorMarca;
    /** Nombre del doctor del membrete, para el nombre del archivo (null = buscarlo por doctorMarca). */
    public final String doctorMarcaNombre;
    /** "consulta" o "histeroscopia": primera parte del nombre del archivo. */
    public final String motivo;

    private OpcionesPdf(List<DocumentoPaciente> documentos, boolean incluirReportes, String doctorMarca,
                        String doctorMarcaNombre, String motivo) {
        this.documentos = documentos;
        this.incluirReportes = incluirReportes;
        this.doctorMarca = doctorMarca;
        this.doctorMarcaNombre = doctorMarcaNombre;
        this.motivo = motivo;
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

        //consulta o histeroscopia: va al nombre del archivo. Viene elegido el de la
        //mayoría de los documentos (los viejos no tienen motivo).
        JComboBox<String> comboMotivo = new JComboBox<>(new String[]{"Consulta", "Histeroscopia"});
        comboMotivo.setSelectedIndex(NombreArchivo.HISTEROSCOPIA.equals(motivoPrincipal(docs)) ? 1 : 0);
        JPanel filaMotivo = new JPanel(new BorderLayout(8, 0));
        filaMotivo.add(new JLabel("¿Consulta o histeroscopia?"), BorderLayout.WEST);
        filaMotivo.add(comboMotivo, BorderLayout.CENTER);
        abajo.add(filaMotivo);
        JCheckBox reportes = new JCheckBox("Incluir la lista de reportes quirúrgicos", hayReportes);
        reportes.setEnabled(hayReportes);
        if (!sesion.esSecretaria()) {
            abajo.add(reportes);
        }

        //el doctor de la mayoría de los documentos: el membrete por defecto de la secretaria
        String doctorPrincipal = doctorPrincipal(docs);

        JComboBox<Object> combo = null;
        if (sesion.esSecretaria()) {
            combo = new JComboBox<>();
            final JComboBox<Object> c = combo;
            new SwingWorker<List<ActivosAppClient.OpcionMarca>, Void>() {
                @Override
                protected List<ActivosAppClient.OpcionMarca> doInBackground() throws Exception {
                    //con secretaria_escritorio.sql, RLS le deja ver solo las marcas de sus doctores
                    return ActivosAppClient.listarMarcas(sesion);
                }

                @Override
                protected void done() {
                    try {
                        for (ActivosAppClient.OpcionMarca o : get()) {
                            c.addItem(o);
                            if (o.doctorId.equals(doctorPrincipal)) c.setSelectedItem(o);
                        }
                    } catch (Exception ignored) {
                        //sin la lista: se usa el doctor de los documentos (ver abajo)
                    }
                }
            }.execute();
            JPanel fila = new JPanel(new BorderLayout(8, 0));
            fila.add(new JLabel("Membrete del doctor:"), BorderLayout.WEST);
            fila.add(combo, BorderLayout.CENTER);
            abajo.add(fila);
        } else if (sesion.esAdmin()) {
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
        String doctorNombre = sesion.esSecretaria() ? null : sesion.nombre;
        if (sesion.esSecretaria()) {
            //si la lista no cargó o ningún doctor tiene membrete configurado, el del
            //doctor de los documentos (sale con su nombre, sin imágenes)
            doctor = doctorPrincipal;
        }
        if (combo != null && combo.getSelectedItem() instanceof ActivosAppClient.OpcionMarca opcion) {
            doctor = opcion.doctorId;
            doctorNombre = opcion.nombre;
        }
        String motivo = comboMotivo.getSelectedIndex() == 1 ? NombreArchivo.HISTEROSCOPIA : NombreArchivo.CONSULTA;
        return new OpcionesPdf(elegidos, reportes.isSelected() && !sesion.esSecretaria(), doctor, doctorNombre, motivo);
    }

    /** El motivo que más se repite en los documentos (null si ninguno tiene). */
    private static String motivoPrincipal(List<DocumentoPaciente> docs) {
        long histeroscopias = docs.stream().filter(d -> NombreArchivo.HISTEROSCOPIA.equals(d.motivo)).count();
        long consultas = docs.stream().filter(d -> NombreArchivo.CONSULTA.equals(d.motivo)).count();
        if (histeroscopias == 0 && consultas == 0) return null;
        return histeroscopias > consultas ? NombreArchivo.HISTEROSCOPIA : NombreArchivo.CONSULTA;
    }

    /** El doctor para quien se subieron más documentos (null si no hay documentos). */
    private static String doctorPrincipal(List<DocumentoPaciente> docs) {
        java.util.Map<String, Integer> cuenta = new java.util.LinkedHashMap<>();
        for (DocumentoPaciente d : docs) {
            if (d.doctorId != null) cuenta.merge(d.doctorId, 1, Integer::sum);
        }
        String mejor = null;
        int max = 0;
        for (var e : cuenta.entrySet()) {
            if (e.getValue() > max) {
                mejor = e.getKey();
                max = e.getValue();
            }
        }
        return mejor;
    }
}
