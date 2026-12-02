import com.formdev.flatlaf.FlatLaf;
import com.intellij.uiDesigner.core.GridConstraints;
import com.intellij.uiDesigner.core.GridLayoutManager;
import com.intellij.uiDesigner.core.Spacer;
import com.itextpdf.io.image.ImageData;
import com.itextpdf.io.image.ImageDataFactory;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;


public class ReportBuilder extends JFrame {
    private JPanel panelDeContenido;
    private JTextField fecha;
    private JTextField nombrePaciente;
    private JTextField cedula;
    private JTextField ars;
    private JTextPane resumenQx;
    private JTextPane postCirugia;
    private JTextField nombreProcedimiento;
    private JButton botonCrearReporte;
    private JTextField enzianP;
    private JTextField enzianO;
    private JTextField enzianT;
    private JTextField enzianA;
    private JTextField enzianB;
    private JTextField enzianC;
    private JTextField enzianF;
    private JButton botonCancelar;
    private JButton botonAgregarImagenes;
    private JTextField enzianO2;
    private JTextField enzianT2;
    private JTextField enzianB2;
    private JTextField edadPaciente;
    private JButton botonNuevoReporte;
    private JToolBar mainToolbar;
    private JButton botonReportesGuradados;
    private JButton botonCerrarSesion;
    private JButton botonVistaPreviaPDF;
    private JButton botonGuardarCambios;

    private Reporte reporte;
    private SaveButtonListener saveButtonListener;
    private List<DialogoImagenes.ImagenComentario> imagenesComentarios = new ArrayList<>();

    private final SesionSupabase sesion;
    private JComboBox<SupabaseReportesClient.DoctorInfo> comboAsignarDoctor;
    private List<SupabaseReportesClient.DoctorInfo> listaDoctores;
    private boolean cargadoDesdeBorrador = false;
    //marca (logo, sello, marca de agua, encabezado, firma) por doctor_id, para no
    //descargarla otra vez en cada vista previa; se usa desde los SwingWorker
    private final Map<String, ActivosAppClient.MarcaDoctor> marcasCache = new HashMap<>();
    //admin-only: con qué membrete imprimir. El primer elemento (MEMBRETE_DEL_ASIGNADO)
    //significa "el del doctor asignado"; los demás son ActivosAppClient.OpcionMarca
    private JComboBox<Object> comboMembrete;
    private static final String MEMBRETE_DEL_ASIGNADO = "Del doctor asignado";
    private BuscadorPacientes buscadorPacientes;
    private JComboBox<String> comboTipoDocumento;
    private boolean ajustandoTipoDocumento = false;

    /**
     * The branding for the given doctor, from the cache when it's complete.
     * A cached entry whose images failed to download is fetched again.
     */
    private ActivosAppClient.MarcaDoctor obtenerMarca(String doctorId) throws IOException, InterruptedException {
        synchronized (marcasCache) {
            ActivosAppClient.MarcaDoctor marca = marcasCache.get(doctorId);
            if (marca == null || marca.incompleta) {
                marca = ActivosAppClient.cargarMarca(sesion, doctorId);
                marcasCache.put(doctorId, marca);
            }
            return marca;
        }
    }

    /**
     * Whose branding the PDF uses: the one an admin picked in "Membrete", or
     * else the report's own doctor (doctor_id), never simply whoever is logged
     * in. Call on the EDT, after actualizarDoctorAsignado().
     */
    private String doctorDeLaMarca() {
        if (comboMembrete != null && comboMembrete.getSelectedItem() instanceof ActivosAppClient.OpcionMarca opcion) {
            return opcion.doctorId;
        }
        return reporte.getDoctorId() != null ? reporte.getDoctorId() : sesion.userId;
    }

    /**
     * Back to "Del doctor asignado", so a picked branding never carries over to the next report.
     */
    private void reiniciarMembrete() {
        if (comboMembrete != null && comboMembrete.getItemCount() > 0) {
            comboMembrete.setSelectedIndex(0);
        }
    }

    /**
     * A JTextPane inside a JScrollPane reports a preferred size that grows
     * with its text (very wide or very tall), and the form's layout reads
     * that every time it re-validates - e.g. when the progress/confirmation
     * dialogs close after generating or saving. That made the whole form
     * stretch or shift once the big text areas had content. Freezing each
     * scroll pane at its current (empty) preferred size keeps the startup
     * look exactly as it was and makes the layout independent of the text.
     * Done in code rather than the .form so it survives regenerating the UI.
     */
    private static void fijarTamanoDeAreasDeTexto(JComponent... areas) {
        for (JComponent area : areas) {
            Container scroll = SwingUtilities.getAncestorOfClass(JScrollPane.class, area);
            if (scroll != null) {
                scroll.setPreferredSize(scroll.getPreferredSize());
            }
        }
    }

    /**
     * Adds a Cédula / Pasaporte selector inside the document field (the label
     * next to it becomes "Documento") and makes the
     * document field format itself while typing: a cedula only accepts digits
     * and adds the dashes (000-0000000-0) on its own, a passport accepts
     * letters and digits in capitals. What gets saved is always without
     * formatting (see documentoSinFormato); the dashes come back when shown.
     * Done in code, so the .form file is untouched.
     */
    private void instalarSelectorDeDocumento() {
        JLabel etiqueta = null;
        for (Component c : panelDeContenido.getComponents()) {
            if (c instanceof JLabel l && "Cédula".equals(l.getText())) {
                etiqueta = l;
                break;
            }
        }
        if (etiqueta == null) {
            return;
        }

        comboTipoDocumento = new JComboBox<>(new String[]{"Cédula", "Pasaporte"});
        if (UIManager.getLookAndFeel() instanceof FlatLaf) {
            //the selector goes INSIDE the document field, at its left edge, so the row
            //reads "Documento  [Cédula v | 001-1234567-8]" and looks like every other row
            etiqueta.setText("Documento");
            comboTipoDocumento.putClientProperty("FlatLaf.style",
                    "borderWidth: 0; focusWidth: 0; innerFocusWidth: 0; arc: 0; padding: 0,6,0,2; "
                            + "buttonBackground: null; buttonEditableBackground: null; buttonFocusedBackground: null; "
                            + "buttonSeparatorWidth: 0; buttonArrowColor: #00ACC1");
            comboTipoDocumento.setBackground(UIManager.getColor("TextField.background"));
            comboTipoDocumento.setFocusable(false); //Tab goes straight to typing the number
            comboTipoDocumento.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            JPanel dentroDelCampo = new JPanel(new BorderLayout());
            dentroDelCampo.setOpaque(false);
            dentroDelCampo.add(comboTipoDocumento, BorderLayout.CENTER);
            dentroDelCampo.add(new JSeparator(SwingConstants.VERTICAL), BorderLayout.EAST);
            cedula.putClientProperty("JTextField.leadingComponent", dentroDelCampo);
        } else {
            //without FlatLaf the field can't hold the selector: keep it in place of the label
            panelDeContenido.remove(etiqueta);
            panelDeContenido.add(comboTipoDocumento, new GridConstraints(4, 1, 1, 1,
                    GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE,
                    GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED,
                    null, new Dimension(138, -1), null, 0, false));
        }

        comboTipoDocumento.addActionListener(e -> {
            if (ajustandoTipoDocumento) {
                return;
            }
            //the doctor changed the type: run the text through the filter again under the new
            //rules, and the report no longer belongs to the previously picked patient
            buscadorPacientes.sinBusqueda(() -> cedula.setText(cedula.getText()));
            reporte.setPaciente(null);
        });

        ((AbstractDocument) cedula.getDocument()).setDocumentFilter(new FiltroDocumento(cedula, this::tipoDocumentoSeleccionado));
    }

    private String tipoDocumentoSeleccionado() {
        return comboTipoDocumento != null && comboTipoDocumento.getSelectedIndex() == 1
                ? Documento.PASAPORTE : Documento.CEDULA;
    }

    private void setTipoDocumento(String tipo) {
        if (comboTipoDocumento == null) {
            return;
        }
        ajustandoTipoDocumento = true;
        try {
            comboTipoDocumento.setSelectedIndex(Documento.PASAPORTE.equals(tipo) ? 1 : 0);
        } finally {
            ajustandoTipoDocumento = false;
        }
    }

    /**
     * The document exactly as it is saved: no dashes or spaces.
     */
    private String documentoSinFormato() {
        return Documento.paraGuardar(tipoDocumentoSeleccionado(), cedula.getText());
    }

    private static ImageData cargarImagenDeRecursos(String ruta) {
        try (InputStream in = ReportBuilder.class.getResourceAsStream(ruta)) {
            if (in == null) {
                return null;
            }
            return ImageDataFactory.create(in.readAllBytes());
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Constructor for the ReportBuilder Form
     *
     * @param sesion the session of the logged-in user
     */
    public ReportBuilder(SesionSupabase sesion) {
        this.sesion = sesion;
        reporte = new Reporte();

        $$$setupUI$$$();
        fijarTamanoDeAreasDeTexto(resumenQx, postCirugia);
        instalarSelectorDeDocumento();

        //suggests existing patients while typing a name or document (cedula/passport); picking one
        //links the report to that patient's UID, typing a different document drops the link
        buscadorPacientes = new BuscadorPacientes(sesion, nombrePaciente, cedula,
                paciente -> {
                    setTipoDocumento(paciente.tipoDocumento);
                    reporte.setPaciente(paciente);
                },
                () -> reporte.setPaciente(null));
        setTitle("Crear Nuevo Reporte");
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);


        //clicking the X calls cerrarSesion() (which already confirms before discarding unsaved work)
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                salirCompletamente();
            }
        });

        setContentPane(panelDeContenido);

        //ESC also calls cerrarSesion()
        panelDeContenido.registerKeyboardAction(e -> cerrarSesion(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        pack();

        //sets the frame location to the center of the screen
        setLocationRelativeTo(null);

        //save button event listener
        botonCrearReporte.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                generarReporte();
            }
        });

        //cancel button event listener
        botonCancelar.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                cancelarReporte();
            }
        });

        //add images button event action listener
        botonAgregarImagenes.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                DialogoImagenes dialogoImagenes = new DialogoImagenes(imagenesComentarios);
                dialogoImagenes.setVisible(true);

                if (dialogoImagenes.isAceptado()) {
                    imagenesComentarios = dialogoImagenes.getResultado();
                    JOptionPane.showMessageDialog(panelDeContenido, imagenesComentarios.size() + " imagen(es) en el reporte");
                }

            }
        });

        //crearNuevoReporte action listener
        botonNuevoReporte.addActionListener(e -> nuevoReporte());

        //open previous report
        botonReportesGuradados.addActionListener(e -> abrirReporteGuardado());

        //log out
        botonCerrarSesion.addActionListener(e -> cerrarSesion());

        //only usable once a report has actually been loaded
        botonGuardarCambios.addActionListener(e -> guardarCambios());

        //preview report before generating
        botonVistaPreviaPDF.addActionListener(e -> vistaPreviaReporte());

        //fecha is now picked via calendar popup instead of free text, stored as dd/mm/yyyy
        SelectorFecha.adjuntarA(fecha);

        //ARS: lista desplegable editable; el texto se sigue leyendo y guardando con ars.getText()
        SelectorArs.adjuntarA(ars);

        //fecha, nombre, cédula/pasaporte y ARS son obligatorios (ver faltanCamposObligatorios):
        //el borde rojo de un campo que faltaba se quita en cuanto se escribe en él
        for (JTextField campo : new JTextField[]{fecha, nombrePaciente, cedula, ars}) {
            campo.getDocument().addDocumentListener(new DocumentListener() {
                public void insertUpdate(DocumentEvent e) {
                    quitarMarcaDeError(campo);
                }

                public void removeUpdate(DocumentEvent e) {
                }

                public void changedUpdate(DocumentEvent e) {
                }
            });
        }

        //admin-only: assign/reassign this report to a specific doctor
        if (sesion.esAdmin()) {
            comboAsignarDoctor = new JComboBox<>();
            comboAsignarDoctor.setPreferredSize(new Dimension(200, comboAsignarDoctor.getPreferredSize().height));
            comboAsignarDoctor.setMaximumSize(comboAsignarDoctor.getPreferredSize());
            mainToolbar.addSeparator();
            mainToolbar.add(new JLabel("Asignar a: "));
            mainToolbar.add(comboAsignarDoctor);
            cargarListaDeDoctores();

            //which doctor's logo, stamp, watermark and header text the PDF uses;
            //defaults to the assigned doctor's
            comboMembrete = new JComboBox<>();
            comboMembrete.addItem(MEMBRETE_DEL_ASIGNADO);
            comboMembrete.setToolTipText("Logo, sello, marca de agua y encabezado con los que se imprime el PDF");
            comboMembrete.setPreferredSize(new Dimension(200, comboMembrete.getPreferredSize().height));
            comboMembrete.setMaximumSize(comboMembrete.getPreferredSize());
            mainToolbar.addSeparator();
            mainToolbar.add(new JLabel("Membrete: "));
            mainToolbar.add(comboMembrete);
            cargarListaDeMarcas();
        }


        //"Expedientes": documentos que suben las secretarias y reportes de cada paciente,
        //con el aviso de documentos nuevos; va después de "Acceder Reportes Guardados"
        AccesoExpediente.instalar(mainToolbar, 2, sesion, () -> reporte.getPaciente(), this::cargarReportePorId);

        //set the frame visible
        setVisible(true);

        //avisa al doctor si alguno de sus pacientes tiene una cédula mal escrita
        //(marcada como pasaporte por la migración) y le deja corregirla
        CorreccionDocumentos.revisarAlIniciar(this, sesion);

        //prevents the text being highlighted when switching back to the app
        addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                SwingUtilities.invokeLater(() -> {

                    Component enfocado = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
                    if (enfocado instanceof JTextComponent campo) {
                        campo.setCaretPosition(campo.getCaretPosition());
                    }
                });
            }
        });

        //check for new version in background
        VersionChecker.verificarActualizacion(this);

    }

    public void setSaveButtonListener(SaveButtonListener listener) {
        this.saveButtonListener = listener;
    }

    public void vistaPreviaReporte() {
        reporte.setFecha(fecha.getText());
        actualizarDoctorAsignado();
        reporte.setNombre(nombrePaciente.getText());
        reporte.setEdad(edadPaciente.getText());
        reporte.setCedula(documentoSinFormato());
        reporte.setTipoDocumento(tipoDocumentoSeleccionado());
        reporte.setArs(ars.getText());
        reporte.setProcedimiento(nombreProcedimiento.getText());
        reporte.setEnzianP(enzianP.getText());
        reporte.setEnzianO(enzianO.getText());
        reporte.setEnzianO2(enzianO2.getText());
        reporte.setEnzianT(enzianT.getText());
        reporte.setEnzianT2(enzianT2.getText());
        reporte.setEnzianA(enzianA.getText());
        reporte.setEnzianB(enzianB.getText());
        reporte.setEnzianB2(enzianB2.getText());
        reporte.setEnzianC(enzianC.getText());
        reporte.setEnzianF(enzianF.getText());
        reporte.setResumenQx(resumenQx.getText());
        reporte.setPostQx(postCirugia.getText());

        final String doctorMarca = doctorDeLaMarca();
        JDialog progreso = DialogoProgreso.mostrar(panelDeContenido, "Generando vista previa");

        SwingWorker<File, Void> worker = new SwingWorker<>() {
            private Exception error;

            @Override
            protected File doInBackground() {
                try {
                    File temporal = File.createTempFile("vista_previa_", ".pdf");
                    temporal.deleteOnExit();
                    PdfReportGenerator.generar(reporte, imagenesComentarios, temporal, obtenerMarca(doctorMarca));
                    return temporal;
                } catch (Exception e) {
                    error = e;
                    return null;
                }
            }

            @Override
            protected void done() {
                progreso.dispose();

                if (error != null) {
                    JOptionPane.showMessageDialog(panelDeContenido, "Error al generar la vista previa: " + error.getMessage(),
                            "Error", JOptionPane.ERROR_MESSAGE);
                    return;
                }

                try {
                    File temporal = get();
                    if (temporal != null) {
                        Desktop.getDesktop().open(temporal);
                    }
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(panelDeContenido, "No se pudo abrir la vista previa: " + e.getMessage(),
                            "Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        };

        worker.execute();
        progreso.setVisible(true);
    }


    /**
     * Fecha, nombre, cédula (o pasaporte) y ARS son obligatorios para generar
     * o guardar un reporte. Si falta alguno, marca en rojo los que faltan,
     * pone el cursor en el primero y muestra un mensaje que los nombra.
     * Devuelve true si falta algo (y entonces no se debe seguir).
     * <p>
     * La vista previa no lo exige, para poder revisar un reporte a medias.
     */
    private boolean faltanCamposObligatorios(String accion) {
        List<String> faltan = new ArrayList<>();
        JComponent primero = null;

        if (fecha.getText().isBlank()) {
            faltan.add("Fecha");
            marcarError(fecha);
            primero = fecha;
        }
        if (nombrePaciente.getText().isBlank()) {
            faltan.add("Nombre");
            marcarError(nombrePaciente);
            if (primero == null) primero = nombrePaciente;
        }
        String documento = documentoSinFormato();
        boolean esPasaporte = Documento.PASAPORTE.equals(tipoDocumentoSeleccionado());
        if (documento.isEmpty()) {
            faltan.add(esPasaporte ? "Pasaporte" : "Cédula");
        } else if (!esPasaporte && documento.length() != Documento.LARGO_CEDULA) {
            faltan.add("Cédula completa (tiene " + documento.length() + " de " + Documento.LARGO_CEDULA + " dígitos)");
        }
        if (documento.isEmpty() || (!esPasaporte && documento.length() != Documento.LARGO_CEDULA)) {
            marcarError(cedula);
            if (primero == null) primero = cedula;
        }
        if (ars.getText().isBlank()) {
            faltan.add("ARS");
            marcarError(ars);
            if (primero == null) primero = ars;
        }

        if (faltan.isEmpty()) {
            return false;
        }
        if (primero != null && primero != fecha) {
            primero.requestFocusInWindow(); //la fecha se elige con el calendario: solo se marca
        }
        JOptionPane.showMessageDialog(panelDeContenido,
                "Para " + accion + " faltan estos datos obligatorios:\n\n• " + String.join("\n• ", faltan),
                "Faltan datos", JOptionPane.WARNING_MESSAGE);
        return true;
    }

    /**
     * Borde rojo (FlatLaf). En la ARS se marca la lista desplegable que contiene el campo.
     */
    private static void marcarError(JTextField campo) {
        Component c = SwingUtilities.getAncestorOfClass(JComboBox.class, campo);
        ((JComponent) (c != null ? c : campo)).putClientProperty("JComponent.outline", "error");
    }

    private static void quitarMarcaDeError(JTextField campo) {
        Component c = SwingUtilities.getAncestorOfClass(JComboBox.class, campo);
        ((JComponent) (c != null ? c : campo)).putClientProperty("JComponent.outline", null);
    }

    /**
     * Generates a report with the information filled in by the user
     */
    private void generarReporte() {
        if (faltanCamposObligatorios("generar el reporte")) {
            return;
        }

        reporte.setFecha(fecha.getText());
        actualizarDoctorAsignado();
        reporte.setNombre(nombrePaciente.getText());
        reporte.setEdad(edadPaciente.getText());
        reporte.setCedula(documentoSinFormato());
        reporte.setTipoDocumento(tipoDocumentoSeleccionado());
        reporte.setArs(ars.getText());
        reporte.setProcedimiento(nombreProcedimiento.getText());
        reporte.setEnzianP(enzianP.getText());
        reporte.setEnzianO(enzianO.getText());
        reporte.setEnzianO2(enzianO2.getText());
        reporte.setEnzianT(enzianT.getText());
        reporte.setEnzianT2(enzianT2.getText());
        reporte.setEnzianA(enzianA.getText());
        reporte.setEnzianB(enzianB.getText());
        reporte.setEnzianB2(enzianB2.getText());
        reporte.setEnzianC(enzianC.getText());
        reporte.setEnzianF(enzianF.getText());
        reporte.setResumenQx(resumenQx.getText());
        reporte.setPostQx(postCirugia.getText());


        JFileChooser guardarComo = new JFileChooser();
        guardarComo.setDialogTitle("Guardar Como");
        guardarComo.setSelectedFile(new File(nombreArchivo(reporte.getNombre())));

        if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            File escritorio = new File(System.getProperty("user.home"), "Desktop");
            if (escritorio.exists()) {
                guardarComo.setCurrentDirectory(escritorio);
            }

            File volumes = new File("/Volumes");
            if (volumes.exists()) {
                JPanel accesorio = new JPanel();
                accesorio.setLayout(new BoxLayout(accesorio, BoxLayout.Y_AXIS));
                accesorio.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
                JButton irAUnidades = new JButton("Unidades Externas");
                irAUnidades.addActionListener(ev -> guardarComo.setCurrentDirectory(volumes));
                accesorio.add(irAUnidades);
                guardarComo.setAccessory(accesorio);
            }
        }

        int resultado = guardarComo.showSaveDialog(panelDeContenido);
        if (resultado != JFileChooser.APPROVE_OPTION) {
            return;
        }

        File destino = guardarComo.getSelectedFile();
        if (!destino.getName().toLowerCase().endsWith(".pdf")) {
            destino = new File(destino.getParentFile(), destino.getName() + ".pdf");
        }

        final File destinoArchivo = destino;
        final String doctorMarca = doctorDeLaMarca();

        JDialog progreso = DialogoProgreso.mostrar(panelDeContenido, "Generando reporte");

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            private Exception error;
            private Exception errorGuardado;

            @Override
            protected Void doInBackground() {
                try {
                    PdfReportGenerator.generar(reporte, imagenesComentarios, destinoArchivo, obtenerMarca(doctorMarca));
                } catch (Exception e) {
                    error = e;
                }
                try {
                    SupabaseReportesClient.guardarReporte(sesion, reporte, "finalizado", imagenesComentarios);
                } catch (Exception e) {
                    errorGuardado = e;
                }
                return null;
            }

            @Override
            protected void done() {
                progreso.dispose();

                if (error != null) {
                    JOptionPane.showMessageDialog(panelDeContenido, "Error al generar el PDF: " + error.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                    return;
                }

                if (saveButtonListener != null) {
                    saveButtonListener.onSaveClicked(reporte);
                }

                if (errorGuardado != null) {
                    JOptionPane.showMessageDialog(panelDeContenido, "El PDF se generó correctamente, pero no se pudo guardar en la nube: " + errorGuardado.getMessage(), "Advertencia", JOptionPane.WARNING_MESSAGE);
                }

                Object[] opciones = {"Abrir", "Cerrar"};
                int opcion = JOptionPane.showOptionDialog(panelDeContenido, "Reporte guardado correctamente.", "Reporte Generado",
                        JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE, null, opciones, opciones[0]);

                if (opcion == 0) {
                    try {
                        Desktop.getDesktop().open(destinoArchivo);
                    } catch (Exception e) {
                        JOptionPane.showMessageDialog(panelDeContenido, "No se pudo abrir el archivo: " + e.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                    }
                }

            }
        };

        worker.execute();
        progreso.setVisible(true);

    }

    /**
     * Opens a report that has been saved to be edited
     */
    private void abrirReporteGuardado() {
        JDialog progreso = DialogoProgreso.mostrar(panelDeContenido, "Cargando reportes guardados...");

        SwingWorker<List<SupabaseReportesClient.ResumenBorrador>, Void> worker = new SwingWorker<>() {
            private Exception error;
            private Map<String, String> nombresPorDoctorId;

            @Override
            protected List<SupabaseReportesClient.ResumenBorrador> doInBackground() {
                try {
                    List<SupabaseReportesClient.ResumenBorrador> lista = SupabaseReportesClient.listarReportes(sesion);

                    if (sesion.esAdmin()) {
                        nombresPorDoctorId = new HashMap<>();
                        for (SupabaseReportesClient.DoctorInfo perfil : SupabaseReportesClient.listarTodosLosPerfiles(sesion)) {
                            nombresPorDoctorId.put(perfil.id, perfil.nombre);
                        }
                    }

                    return lista;
                } catch (Exception e) {
                    error = e;
                    return null;
                }
            }

            @Override
            protected void done() {
                progreso.dispose();

                if (error != null) {
                    JOptionPane.showMessageDialog(panelDeContenido, "No se pudo cargar la lista de reportes: " + error.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
                    return;
                }

                List<SupabaseReportesClient.ResumenBorrador> lista;
                try {
                    lista = get();
                } catch (Exception e) {
                    return;
                }

                SupabaseReportesClient.ResumenBorrador elegido;
                if (nombresPorDoctorId != null) {
                    elegido = DialogoBorradores.mostrar(ReportBuilder.this, lista, nombresPorDoctorId);
                } else {
                    elegido = DialogoBorradores.mostrar(ReportBuilder.this, lista);
                }
                if (elegido != null) {
                    cargarReportePorId(elegido.id);
                }

            }

        };

        worker.execute();
        progreso.setVisible(true);

    }

    /**
     * Searches for the report to be loaded by id
     *
     * @param id the id of the report generated by Supabase
     */
    private void cargarReportePorId(String id) {
        JDialog progreso = DialogoProgreso.mostrar(panelDeContenido, "Abriendo reporte...");

        SwingWorker<SupabaseReportesClient.ResultadoCarga, Void> worker = new SwingWorker<>() {
            private Exception error;

            @Override
            protected SupabaseReportesClient.ResultadoCarga doInBackground() {
                try {
                    return SupabaseReportesClient.cargarReporte(sesion, id);
                } catch (Exception e) {
                    error = e;
                    return null;
                }
            }

            @Override
            protected void done() {
                progreso.dispose();

                if (error != null) {
                    JOptionPane.showMessageDialog(panelDeContenido, "No se pudo abrir el reporte: " + error.getMessage(),
                            "Error", JOptionPane.ERROR_MESSAGE);
                    return;
                }

                try {
                    SupabaseReportesClient.ResultadoCarga resultado = get();
                    cargarDatosEnFormulario(resultado.reporte, resultado.imagenes);
                } catch (Exception ignored) {
                }
            }
        };

        worker.execute();
        progreso.setVisible(true);

    }

    /**
     *
     */
    private void cargarListaDeDoctores() {
        SwingWorker<List<SupabaseReportesClient.DoctorInfo>, Void> worker = new SwingWorker<>() {

            @Override
            protected List<SupabaseReportesClient.DoctorInfo> doInBackground() {
                try {
                    return SupabaseReportesClient.listarDoctores(sesion);
                } catch (Exception e) {
                    return List.of();
                }
            }

            @Override
            protected void done() {
                try {
                    listaDoctores = get();
                    for (SupabaseReportesClient.DoctorInfo doctor : listaDoctores) {
                        comboAsignarDoctor.addItem(doctor);
                    }
                    seleccionarDoctorEnCombo(sesion.userId);
                } catch (Exception ignored) {
                }
            }
        };
        worker.execute();
    }

    /**
     * Fills the admin-only "Membrete" selector with every doctor that has
     * branding set up (marca_doctor). If it fails, only "Del doctor asignado"
     * stays, which is the normal behavior anyway.
     */
    private void cargarListaDeMarcas() {
        SwingWorker<List<ActivosAppClient.OpcionMarca>, Void> worker = new SwingWorker<>() {

            @Override
            protected List<ActivosAppClient.OpcionMarca> doInBackground() {
                try {
                    return ActivosAppClient.listarMarcas(sesion);
                } catch (Exception e) {
                    return List.of();
                }
            }

            @Override
            protected void done() {
                try {
                    for (ActivosAppClient.OpcionMarca opcion : get()) {
                        comboMembrete.addItem(opcion);
                    }
                } catch (Exception ignored) {
                }
            }
        };
        worker.execute();
    }

    private void actualizarDoctorAsignado() {
        if (comboAsignarDoctor != null) {
            SupabaseReportesClient.DoctorInfo seleccionado = (SupabaseReportesClient.DoctorInfo) comboAsignarDoctor.getSelectedItem();
            if (seleccionado != null) {
                reporte.setDoctorId(seleccionado.id);
            }
        }
    }

    private void seleccionarDoctorEnCombo(String doctorId) {
        if (comboAsignarDoctor == null || doctorId == null) {
            return;
        }
        for (int i = 0; i < comboAsignarDoctor.getItemCount(); i++) {
            if (doctorId.equals(comboAsignarDoctor.getItemAt(i).id)) {
                comboAsignarDoctor.setSelectedIndex(i);
                return;
            }
        }
    }

    /**
     * Loads the information of the saved report onto the form
     *
     * @param cargado  the saved report information
     * @param imagenes the saved images from the report
     */
    private void cargarDatosEnFormulario(Reporte cargado, List<DialogoImagenes.ImagenComentario> imagenes) {
        reporte = cargado;
        imagenesComentarios = imagenes;
        cargadoDesdeBorrador = true;
        seleccionarDoctorEnCombo(cargado.getDoctorId());
        reiniciarMembrete();

        fecha.setText(safe(cargado.getFecha()));
        buscadorPacientes.sinBusqueda(() -> {
            setTipoDocumento(cargado.getTipoDocumento()); //before the text, which is formatted according to the type
            nombrePaciente.setText(safe(cargado.getNombre()));
            cedula.setText(safe(cargado.getCedula()));
        });
        edadPaciente.setText(safe(cargado.getEdad()));
        ars.setText(safe(cargado.getArs()));
        nombreProcedimiento.setText(safe(cargado.getProcedimiento()));
        enzianP.setText(safe(cargado.getEnzianP()));
        enzianO.setText(safe(cargado.getEnzianO()));
        enzianO2.setText(safe(cargado.getEnzianO2()));
        enzianT.setText(safe(cargado.getEnzianT()));
        enzianT2.setText(safe(cargado.getEnzianT2()));
        enzianA.setText(safe(cargado.getEnzianA()));
        enzianB.setText(safe(cargado.getEnzianB()));
        enzianB2.setText(safe(cargado.getEnzianB2()));
        enzianC.setText(safe(cargado.getEnzianC()));
        enzianF.setText(safe(cargado.getEnzianF()));
        resumenQx.setText(safe(cargado.getResumenQx()));
        postCirugia.setText(safe(cargado.getPostQx()));

        JOptionPane.showMessageDialog(panelDeContenido,
                "Reporte cargado con " + imagenesComentarios.size() + " imagen(es).");
    }

    /**
     * Checks if a string is null
     *
     * @param texto the string to be checked
     * @return a blank string if the string is null, the text otherwise
     */
    private static String safe(String texto) {
        return texto == null ? "" : texto;
    }

    /**
     * Updates the currently loaded report's data in Supabase
     */
    private void guardarCambios() {
        if (!cargadoDesdeBorrador) {
            return;
        }
        if (faltanCamposObligatorios("guardar los cambios")) {
            return;
        }

        reporte.setFecha(fecha.getText());
        actualizarDoctorAsignado();
        reporte.setNombre(nombrePaciente.getText());
        reporte.setEdad(edadPaciente.getText());
        reporte.setCedula(documentoSinFormato());
        reporte.setTipoDocumento(tipoDocumentoSeleccionado());
        reporte.setArs(ars.getText());
        reporte.setProcedimiento(nombreProcedimiento.getText());
        reporte.setEnzianP(enzianP.getText());
        reporte.setEnzianO(enzianO.getText());
        reporte.setEnzianO2(enzianO2.getText());
        reporte.setEnzianT(enzianT.getText());
        reporte.setEnzianT2(enzianT2.getText());
        reporte.setEnzianA(enzianA.getText());
        reporte.setEnzianB(enzianB.getText());
        reporte.setEnzianB2(enzianB2.getText());
        reporte.setEnzianC(enzianC.getText());
        reporte.setEnzianF(enzianF.getText());
        reporte.setResumenQx(resumenQx.getText());
        reporte.setPostQx(postCirugia.getText());

        JDialog progreso = DialogoProgreso.mostrar(panelDeContenido, "Guardando cambios...");

        SwingWorker<Void, Void> worker = new SwingWorker<>() {
            private Exception error;

            @Override
            protected Void doInBackground() {
                try {
                    SupabaseReportesClient.guardarReporte(sesion, reporte, "finalizado", imagenesComentarios);
                } catch (Exception e) {
                    error = e;
                }
                return null;
            }

            @Override
            protected void done() {
                progreso.dispose();
                if (error != null) {
                    JOptionPane.showMessageDialog(panelDeContenido, "No se pudieron guardar los cambios: " + error.getMessage(),
                            "Error", JOptionPane.ERROR_MESSAGE);
                    return;
                }
                JOptionPane.showMessageDialog(panelDeContenido, "Cambios guardados correctamente.");
            }
        };

        worker.execute();
        progreso.setVisible(true);

    }

    private void cancelarReporte() {

    }

    /**
     * Logs out the active user
     */
    private void cerrarSesion() {
        int confirmacion = JOptionPane.showConfirmDialog(panelDeContenido, "¿Deseas cerrar sesión? Se perderán los datos no guardados.", "Cerrar Sesión", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (confirmacion != JOptionPane.YES_OPTION) {
            return;
        }

        SupabaseAuthClient.cerrarSesion();
        dispose();

        SesionSupabase nuevaSesion = LogInForm.mostrar(null);
        if (nuevaSesion != null) {
            VentanaSecretaria.abrirVentanaPrincipal(nuevaSesion); //una secretaria no abre el formulario
        } else {
            System.exit(0);
        }

    }

    private void salirCompletamente() {
        int confirmacion = JOptionPane.showConfirmDialog(panelDeContenido, "¿Deseas cerrar sesión y salir? Se perderán los datos no guardados.", "Salir", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);

        if (confirmacion != JOptionPane.YES_OPTION) {
            return;
        }

        SupabaseAuthClient.cerrarSesion();
        dispose();
        System.exit(0);
    }

    /**
     * Clears all the information that has been filled so that a new report can be created
     */
    private void nuevoReporte() {
        //"Mismo paciente" starts a brand-new report (new row, never overwrites the
        //previous one) but keeps the patient's identifying data, so a patient can
        //have as many reports as they have procedures without retyping anything
        Object[] opciones = {"En blanco", "Mismo paciente", "Cancelar"};
        int eleccion = JOptionPane.showOptionDialog(panelDeContenido,
                "¿Desea crear un nuevo reporte? Se perderán los datos sin guardar.\n\n"
                        + "\"Mismo paciente\" conserva nombre, edad, cédula y ARS.",
                "Nuevo Reporte", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, opciones, opciones[0]);

        if (eleccion != 0 && eleccion != 1) {
            return;
        }
        boolean mismoPaciente = (eleccion == 1);
        Paciente pacienteConservado = mismoPaciente ? reporte.getPaciente() : null;

        seleccionarDoctorEnCombo(sesion.userId);
        reiniciarMembrete();
        fecha.setText("");
        for (JTextField campo : new JTextField[]{fecha, nombrePaciente, cedula, ars}) {
            quitarMarcaDeError(campo);
        }
        nombreProcedimiento.setText("");
        if (!mismoPaciente) {
            buscadorPacientes.sinBusqueda(() -> {
                setTipoDocumento(Documento.CEDULA);
                nombrePaciente.setText("");
                cedula.setText("");
            });
            edadPaciente.setText("");
            ars.setText("");
        }
        enzianP.setText("");
        enzianO.setText("");
        enzianO2.setText("");
        enzianT.setText("");
        enzianT2.setText("");
        enzianA.setText("");
        enzianB.setText("");
        enzianB2.setText("");
        enzianC.setText("");
        enzianF.setText("");
        resumenQx.setText("");
        postCirugia.setText("");

        reporte = new Reporte();
        reporte.setPaciente(pacienteConservado); //same patient keeps its link, new report is still a new row
        imagenesComentarios = new ArrayList<>();

    }

    /**
     * File name for the PDF: motivo_doctor_paciente_fecha.pdf (see NombreArchivo)
     *
     * @param nombre the name of the patient
     * @return e.g. histeroscopia_Dra. Ana Pérez_María López_30-11-2026.pdf
     */
    private String nombreArchivo(String nombre) {
        //motivo_doctor_paciente_fecha.pdf, como en la app móvil y el expediente.
        //Un reporte es histeroscopia si el procedimiento lo dice; si no, consulta.
        String procedimiento = reporte.getProcedimiento() == null ? "" : reporte.getProcedimiento().toLowerCase();
        String motivo = procedimiento.contains("histeroscop") ? NombreArchivo.HISTEROSCOPIA : NombreArchivo.CONSULTA;
        String doctor = sesion.nombre;
        if (comboAsignarDoctor != null
                && comboAsignarDoctor.getSelectedItem() instanceof SupabaseReportesClient.DoctorInfo elegido
                && elegido.nombre != null && !elegido.nombre.isBlank()) {
            doctor = elegido.nombre;
        }
        return NombreArchivo.pdf(motivo, doctor, nombre, NombreArchivo.fechaDelFormulario(reporte.getFecha()));
    }

    /**
     * Custom designs for UI buttons
     */
    private void createUIComponents() {
        botonCrearReporte = new BotonColoreado();
        botonCancelar = new BotonColoreado();
        botonNuevoReporte = new BotonColoreado();
        botonReportesGuradados = new BotonColoreado();
        botonCerrarSesion = new BotonColoreado();
        botonVistaPreviaPDF = new BotonColoreado();
        botonAgregarImagenes = new BotonColoreado();
        botonGuardarCambios = new BotonColoreado();
    }


    /**
     * Method generated by IntelliJ IDEA GUI Designer
     * >>> IMPORTANT!! <<<
     * DO NOT edit this method OR call it in your code!
     *
     * @noinspection ALL
     */
    private void $$$setupUI$$$() {
        createUIComponents();
        panelDeContenido = new JPanel();
        panelDeContenido.setLayout(new GridLayoutManager(20, 6, new Insets(10, 0, 0, 0), -1, -1));
        panelDeContenido.setMinimumSize(new Dimension(500, 550));
        panelDeContenido.setPreferredSize(new Dimension(900, 700));
        final JLabel label1 = new JLabel();
        label1.setText("Fecha (dd/mm/aaaa)");
        panelDeContenido.add(label1, new GridConstraints(1, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 0, false));
        nombrePaciente = new JTextField();
        panelDeContenido.add(nombrePaciente, new GridConstraints(2, 2, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JLabel label2 = new JLabel();
        label2.setText("Nombre");
        panelDeContenido.add(label2, new GridConstraints(2, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 0, false));
        cedula = new JTextField();
        panelDeContenido.add(cedula, new GridConstraints(4, 2, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JLabel label3 = new JLabel();
        label3.setText("Cédula");
        panelDeContenido.add(label3, new GridConstraints(4, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 0, false));
        ars = new JTextField();
        panelDeContenido.add(ars, new GridConstraints(5, 2, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JLabel label4 = new JLabel();
        label4.setText("ARS");
        panelDeContenido.add(label4, new GridConstraints(5, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 0, false));
        fecha = new JTextField();
        panelDeContenido.add(fecha, new GridConstraints(1, 2, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JScrollPane scrollPane1 = new JScrollPane();
        panelDeContenido.add(scrollPane1, new GridConstraints(16, 1, 1, 4, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        resumenQx = new JTextPane();
        resumenQx.setMinimumSize(new Dimension(7, 15));
        resumenQx.setText("");
        scrollPane1.setViewportView(resumenQx);
        final JScrollPane scrollPane2 = new JScrollPane();
        panelDeContenido.add(scrollPane2, new GridConstraints(18, 1, 1, 4, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_BOTH, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_WANT_GROW, null, null, null, 0, false));
        postCirugia = new JTextPane();
        postCirugia.setMinimumSize(new Dimension(7, 15));
        scrollPane2.setViewportView(postCirugia);
        final JLabel label5 = new JLabel();
        label5.setText("Resumen del procedimiento:");
        panelDeContenido.add(label5, new GridConstraints(15, 1, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final JLabel label6 = new JLabel();
        label6.setText("Que esperar luego de mi procedimiento:");
        panelDeContenido.add(label6, new GridConstraints(17, 1, 1, 3, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        nombreProcedimiento = new JTextField();
        panelDeContenido.add(nombreProcedimiento, new GridConstraints(6, 2, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JLabel label7 = new JLabel();
        label7.setText("Procedimiento");
        panelDeContenido.add(label7, new GridConstraints(6, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 0, false));
        final JLabel label8 = new JLabel();
        label8.setText("#ENZIAN(s)");
        panelDeContenido.add(label8, new GridConstraints(7, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 0, false));
        botonCrearReporte.setBackground(new Color(-15171304));
        botonCrearReporte.setBorderPainted(false);
        botonCrearReporte.setContentAreaFilled(false);
        botonCrearReporte.setForeground(new Color(-1));
        botonCrearReporte.setMargin(new Insets(0, 0, 0, 0));
        botonCrearReporte.setText("Generar Reporte");
        panelDeContenido.add(botonCrearReporte, new GridConstraints(19, 4, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer1 = new Spacer();
        panelDeContenido.add(spacer1, new GridConstraints(1, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final Spacer spacer2 = new Spacer();
        panelDeContenido.add(spacer2, new GridConstraints(2, 5, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        final JLabel label9 = new JLabel();
        label9.setText("P");
        panelDeContenido.add(label9, new GridConstraints(8, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        final JLabel label10 = new JLabel();
        label10.setText("O");
        panelDeContenido.add(label10, new GridConstraints(9, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        final JLabel label11 = new JLabel();
        label11.setText("T");
        panelDeContenido.add(label11, new GridConstraints(10, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        final JLabel label12 = new JLabel();
        label12.setText("A");
        panelDeContenido.add(label12, new GridConstraints(11, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        final JLabel label13 = new JLabel();
        label13.setText("B");
        panelDeContenido.add(label13, new GridConstraints(12, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        final JLabel label14 = new JLabel();
        label14.setText("C");
        panelDeContenido.add(label14, new GridConstraints(13, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        final JLabel label15 = new JLabel();
        label15.setText("F");
        panelDeContenido.add(label15, new GridConstraints(14, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(138, 17), null, 2, false));
        enzianP = new JTextField();
        panelDeContenido.add(enzianP, new GridConstraints(8, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianO = new JTextField();
        panelDeContenido.add(enzianO, new GridConstraints(9, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianT = new JTextField();
        panelDeContenido.add(enzianT, new GridConstraints(10, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianA = new JTextField();
        panelDeContenido.add(enzianA, new GridConstraints(11, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianB = new JTextField();
        panelDeContenido.add(enzianB, new GridConstraints(12, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianC = new JTextField();
        panelDeContenido.add(enzianC, new GridConstraints(13, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianF = new JTextField();
        panelDeContenido.add(enzianF, new GridConstraints(14, 2, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        botonCancelar.setAutoscrolls(false);
        botonCancelar.setBackground(new Color(-9494761));
        botonCancelar.setBorderPainted(false);
        botonCancelar.setContentAreaFilled(false);
        botonCancelar.setForeground(new Color(-1));
        botonCancelar.setHideActionText(true);
        botonCancelar.setOpaque(false);
        botonCancelar.setSelected(false);
        botonCancelar.setText("Cancelar");
        panelDeContenido.add(botonCancelar, new GridConstraints(19, 3, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        final Spacer spacer3 = new Spacer();
        panelDeContenido.add(spacer3, new GridConstraints(1, 4, 6, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, 1, null, null, null, 0, false));
        botonAgregarImagenes.setBackground(new Color(-16732991));
        botonAgregarImagenes.setBorderPainted(false);
        botonAgregarImagenes.setContentAreaFilled(false);
        botonAgregarImagenes.setHideActionText(false);
        botonAgregarImagenes.setText("Agregar Imágenes");
        panelDeContenido.add(botonAgregarImagenes, new GridConstraints(14, 4, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        enzianT2 = new JTextField();
        enzianT2.setText("");
        panelDeContenido.add(enzianT2, new GridConstraints(10, 3, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianB2 = new JTextField();
        enzianB2.setText("");
        panelDeContenido.add(enzianB2, new GridConstraints(12, 3, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        enzianO2 = new JTextField();
        panelDeContenido.add(enzianO2, new GridConstraints(9, 3, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(50, -1), null, 0, false));
        final JLabel label16 = new JLabel();
        label16.setText("Edad");
        panelDeContenido.add(label16, new GridConstraints(3, 1, 1, 1, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_NONE, GridConstraints.SIZEPOLICY_FIXED, GridConstraints.SIZEPOLICY_FIXED, null, null, null, 0, false));
        edadPaciente = new JTextField();
        panelDeContenido.add(edadPaciente, new GridConstraints(3, 2, 1, 2, GridConstraints.ANCHOR_WEST, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(150, -1), null, 0, false));
        final JPanel panel1 = new JPanel();
        panel1.setLayout(new GridLayoutManager(1, 1, new Insets(0, 0, 0, 0), -1, -1));
        panelDeContenido.add(panel1, new GridConstraints(0, 0, 1, 6, GridConstraints.ANCHOR_NORTH, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, GridConstraints.SIZEPOLICY_CAN_SHRINK | GridConstraints.SIZEPOLICY_CAN_GROW, null, null, null, 0, false));
        mainToolbar = new JToolBar();
        mainToolbar.setFloatable(false);
        panel1.add(mainToolbar, new GridConstraints(0, 0, 1, 1, GridConstraints.ANCHOR_CENTER, GridConstraints.FILL_HORIZONTAL, GridConstraints.SIZEPOLICY_WANT_GROW, GridConstraints.SIZEPOLICY_FIXED, null, new Dimension(-1, 20), null, 0, false));
        botonReportesGuradados.setBackground(new Color(-16732991));
        botonReportesGuradados.setBorderPainted(false);
        botonReportesGuradados.setContentAreaFilled(false);
        botonReportesGuradados.setText("Acceder Reportes Guardados");
        mainToolbar.add(botonReportesGuradados);
        final JToolBar.Separator toolBar$Separator1 = new JToolBar.Separator();
        mainToolbar.add(toolBar$Separator1);
        botonNuevoReporte.setBackground(new Color(-16732991));
        botonNuevoReporte.setBorderPainted(false);
        botonNuevoReporte.setContentAreaFilled(false);
        botonNuevoReporte.setText("Nuevo Reporte");
        mainToolbar.add(botonNuevoReporte);
        final JToolBar.Separator toolBar$Separator2 = new JToolBar.Separator();
        mainToolbar.add(toolBar$Separator2);
        botonVistaPreviaPDF.setBackground(new Color(-16732991));
        botonVistaPreviaPDF.setBorderPainted(false);
        botonVistaPreviaPDF.setContentAreaFilled(false);
        botonVistaPreviaPDF.setText("Vista Previa");
        mainToolbar.add(botonVistaPreviaPDF);
        final JToolBar.Separator toolBar$Separator3 = new JToolBar.Separator();
        mainToolbar.add(toolBar$Separator3);
        botonGuardarCambios.setBackground(new Color(-7743138));
        botonGuardarCambios.setBorderPainted(false);
        botonGuardarCambios.setContentAreaFilled(false);
        botonGuardarCambios.setText("Guardar Cambios");
        mainToolbar.add(botonGuardarCambios);
        final JToolBar.Separator toolBar$Separator4 = new JToolBar.Separator();
        mainToolbar.add(toolBar$Separator4);
        botonCerrarSesion.setBackground(new Color(-9494761));
        botonCerrarSesion.setBorderPainted(false);
        botonCerrarSesion.setContentAreaFilled(false);
        botonCerrarSesion.setText("Cerrar Sesión");
        mainToolbar.add(botonCerrarSesion);
    }

    /**
     * @noinspection ALL
     */
    public JComponent $$$getRootComponent$$$() {
        return panelDeContenido;
    }

}
