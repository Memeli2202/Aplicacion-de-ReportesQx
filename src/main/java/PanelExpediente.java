import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Expediente del paciente: buscar un paciente y ver, en un solo lugar, los
 * documentos que subieron las secretarias desde la app móvil y sus reportes
 * quirúrgicos. Desde aquí se generan el PDF del expediente, se marcan los
 * documentos como revisados y se abre un reporte en el formulario.
 *
 * Es un panel para poder usarlo en dos lugares:
 *   - el doctor lo abre como ventana (DialogoExpediente), desde el botón
 *     "Expedientes" del formulario;
 *   - la secretaria lo tiene como ventana principal (VentanaSecretaria).
 *
 * Con una secretaria (modo secretaria):
 *   - no hay pestaña de Reportes (la base de datos tampoco se los deja ver);
 *   - la lista de la izquierda muestra los pacientes con documentos subidos
 *     recientemente para sus doctores, en vez de "documentos nuevos";
 *   - no aparecen "Marcar revisado" ni "Borrar" (eso es del doctor);
 *   - el PDF sale con el membrete del doctor (ver OpcionesPdf).
 * Lo que ve lo decide la base de datos (RLS): solo los documentos de los
 * doctores que atiende y los que ella subió.
 *
 * Todo se construye en código (no hay .form).
 */
public class PanelExpediente extends JPanel {

    private static final Color TEAL = new Color(0x00ACC1);
    private static final Color NARANJA = new Color(0xE65100);
    private static final Color GRIS = new Color(0x616E7C);
    private static final Color BORDE = new Color(0xDADFE3);
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int MINI_ANCHO = 90;
    private static final int MINI_ALTO = 120;

    private final SesionSupabase sesion;
    private final Consumer<String> abrirReporte;
    private final boolean modoSecretaria;

    //izquierda: buscador
    private final JTextField campoBusqueda = new JTextField();
    private final JLabel tituloLista = new JLabel();
    /** Doctores: la lista sin búsqueda muestra "Nuevos" (documentos sin revisar) o "Recientes" (7 días). */
    private final JToggleButton botonNuevos = new JToggleButton("Nuevos", true);
    private final JToggleButton botonRecientes = new JToggleButton("Recientes");
    private int listaActual = 0;
    private final DefaultListModel<Object> modeloLista = new DefaultListModel<>();
    private final JList<Object> lista = new JList<>(modeloLista);
    private final javax.swing.Timer pausaBusqueda;
    private int busquedaActual = 0;

    //derecha: el paciente
    private final CardLayout tarjetas = new CardLayout();
    private final JPanel derecha = new JPanel(tarjetas);
    private final JLabel nombrePaciente = new JLabel();
    private final JLabel documentoPaciente = new JLabel();
    private final JTabbedPane pestanas = new JTabbedPane();
    private final JPanel listaDocumentos = new JPanel();
    private final DefaultTableModel modeloReportes = new DefaultTableModel(new Object[]{"Fecha", "Procedimiento", "Doctor"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JTable tablaReportes = new JTable(modeloReportes);
    private final JButton botonPdf = new BotonColoreado();
    private final JButton botonRevisarTodo = new BotonColoreado();

    private Paciente paciente;
    private List<DocumentoPaciente> documentos = new ArrayList<>();
    private List<DocumentosPacienteClient.ReporteDelPaciente> reportes = new ArrayList<>();
    private final Map<String, String> nombres = new ConcurrentHashMap<>();
    /** storage_path -> bytes, para no descargar dos veces (miniaturas, visor, PDF). */
    private final Map<String, byte[]> archivos = new ConcurrentHashMap<>();
    private int cargaActual = 0;

    /**
     * @param abrirReporte se llama con el id de un reporte para abrirlo en el
     *                     formulario (null en modo secretaria: no hay reportes)
     */
    public PanelExpediente(SesionSupabase sesion, Consumer<String> abrirReporte) {
        super(new BorderLayout());
        this.sesion = sesion;
        this.abrirReporte = abrirReporte;
        this.modoSecretaria = sesion.esSecretaria();
        if (sesion.nombre != null) {
            nombres.put(sesion.userId, sesion.nombre);
        }

        pausaBusqueda = new javax.swing.Timer(300, e -> buscar());
        pausaBusqueda.setRepeats(false);

        JSplitPane division = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, construirIzquierda(), construirDerecha());
        division.setDividerLocation(290);
        division.setBorder(null);
        add(division, BorderLayout.CENTER);

        cargarPacientesConNuevos();
    }

    /** Busca el foco en el buscador (al abrir la ventana). */
    public void enfocarBusqueda() {
        campoBusqueda.requestFocusInWindow();
    }

    // -----------------------------------------------------------------
    // Construcción
    // -----------------------------------------------------------------

    private JComponent construirIzquierda() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBorder(new EmptyBorder(12, 12, 12, 6));

        JPanel arriba = new JPanel(new BorderLayout(0, 6));
        JLabel etiqueta = new JLabel("Buscar paciente");
        campoBusqueda.putClientProperty("JTextField.placeholderText", "Nombre, cédula o pasaporte"); //FlatLaf
        etiqueta.setForeground(GRIS);
        arriba.add(etiqueta, BorderLayout.NORTH);
        arriba.add(campoBusqueda, BorderLayout.CENTER);
        tituloLista.setBorder(new EmptyBorder(6, 0, 0, 0));
        tituloLista.setFont(tituloLista.getFont().deriveFont(Font.BOLD));
        if (modoSecretaria) {
            arriba.add(tituloLista, BorderLayout.SOUTH);
        } else {
            //dos botones unidos, estilo "segmentado" de FlatLaf
            ButtonGroup grupo = new ButtonGroup();
            grupo.add(botonNuevos);
            grupo.add(botonRecientes);
            botonNuevos.putClientProperty("JButton.buttonType", "segmented");
            botonNuevos.putClientProperty("JButton.segmentPosition", "first");
            botonRecientes.putClientProperty("JButton.buttonType", "segmented");
            botonRecientes.putClientProperty("JButton.segmentPosition", "last");
            botonRecientes.setToolTipText("Sus pacientes creados o editados, con reportes guardados o documentos subidos en los últimos 7 días");
            java.awt.event.ActionListener cambiar = e -> {
                if (campoBusqueda.getText().trim().isEmpty()) {
                    cargarPacientesConNuevos();
                } else {
                    campoBusqueda.setText(""); //al vaciar la búsqueda se carga la lista elegida
                }
            };
            botonNuevos.addActionListener(cambiar);
            botonRecientes.addActionListener(cambiar);
            JPanel segmentos = new JPanel(new GridLayout(1, 2, 0, 0));
            segmentos.add(botonNuevos);
            segmentos.add(botonRecientes);
            JPanel abajo = new JPanel(new BorderLayout());
            abajo.setBorder(new EmptyBorder(6, 0, 0, 0));
            abajo.add(segmentos, BorderLayout.NORTH);
            abajo.add(tituloLista, BorderLayout.SOUTH);
            arriba.add(abajo, BorderLayout.SOUTH);
        }
        panel.add(arriba, BorderLayout.NORTH);

        campoBusqueda.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { pausaBusqueda.restart(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { pausaBusqueda.restart(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { pausaBusqueda.restart(); }
        });

        lista.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        lista.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object valor, int i, boolean sel, boolean foco) {
                JLabel c = (JLabel) super.getListCellRendererComponent(l, valor, i, sel, foco);
                c.setBorder(new EmptyBorder(6, 8, 6, 8));
                if (valor instanceof DocumentosPacienteClient.PacienteConNuevos p && modoSecretaria) {
                    //en modo secretaria el número es de documentos subidos recientemente, no "nuevos"
                    c.setText("<html><b>" + html(p.paciente.nombre) + "</b><br><span style='color:#616E7C'>"
                            + p.nuevos + (p.nuevos == 1 ? " documento reciente" : " documentos recientes") + "</span></html>");
                } else if (valor instanceof DocumentosPacienteClient.PacienteConNuevos p) {
                    c.setText("<html><b>" + html(p.paciente.nombre) + "</b><br><span style='color:#E65100'>"
                            + p.nuevos + (p.nuevos == 1 ? " documento nuevo" : " documentos nuevos") + "</span></html>");
                } else if (valor instanceof DocumentosPacienteClient.PacienteReciente p) {
                    c.setText("<html><b>" + html(p.paciente.nombre) + "</b><br><span style='color:#616E7C'>"
                            + html(p.motivoLegible()) + " · " + html(cuandoLegible(p.ultimoCambio)) + "</span></html>");
                } else if (valor instanceof Paciente p) {
                    String doc = p.documento.isEmpty() ? "Sin documento"
                            : Documento.etiqueta(p.tipoDocumento) + ": " + Documento.paraMostrar(p.tipoDocumento, p.documento);
                    c.setText("<html><b>" + html(p.nombre) + "</b><br><span style='color:#616E7C'>" + html(doc) + "</span></html>");
                }
                return c;
            }
        });
        lista.addListSelectionListener(e -> {
            if (e.getValueIsAdjusting()) return;
            Object v = lista.getSelectedValue();
            if (v instanceof DocumentosPacienteClient.PacienteConNuevos p) {
                abrirPaciente(p.paciente);
            } else if (v instanceof DocumentosPacienteClient.PacienteReciente p) {
                abrirPaciente(p.paciente);
            } else if (v instanceof Paciente p) {
                abrirPaciente(p);
            }
        });
        panel.add(new JScrollPane(lista), BorderLayout.CENTER);
        return panel;
    }

    private JComponent construirDerecha() {
        JLabel vacio = new JLabel("Elija un paciente de la lista o búsquelo.", SwingConstants.CENTER);
        vacio.setForeground(GRIS);
        derecha.add(vacio, "vacio");

        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBorder(new EmptyBorder(12, 6, 12, 12));

        JPanel cabecera = new JPanel(new BorderLayout());
        JPanel textos = new JPanel(new GridLayout(2, 1));
        nombrePaciente.setFont(nombrePaciente.getFont().deriveFont(Font.BOLD, nombrePaciente.getFont().getSize2D() + 5f));
        documentoPaciente.setForeground(GRIS);
        textos.add(nombrePaciente);
        textos.add(documentoPaciente);
        cabecera.add(textos, BorderLayout.CENTER);

        JPanel botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        estiloBoton(botonRevisarTodo, "Marcar todo como revisado", new Color(-7743138));
        estiloBoton(botonPdf, "Generar PDF del expediente", TEAL);
        botonRevisarTodo.addActionListener(e -> marcarRevisados(documentosNuevosMios()));
        botonPdf.addActionListener(e -> generarPdf());
        botones.add(botonRevisarTodo);
        botones.add(botonPdf);
        cabecera.add(botones, BorderLayout.EAST);
        panel.add(cabecera, BorderLayout.NORTH);

        listaDocumentos.setLayout(new BoxLayout(listaDocumentos, BoxLayout.Y_AXIS));
        JPanel envoltura = new JPanel(new BorderLayout());
        envoltura.add(listaDocumentos, BorderLayout.NORTH);
        JScrollPane scrollDocs = new JScrollPane(envoltura);
        scrollDocs.getVerticalScrollBar().setUnitIncrement(16);
        scrollDocs.setBorder(null);
        pestanas.addTab("Documentos", scrollDocs);

        tablaReportes.setRowHeight(tablaReportes.getRowHeight() + 8);
        tablaReportes.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        tablaReportes.getColumnModel().getColumn(0).setMaxWidth(110);
        tablaReportes.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) abrirReporteElegido();
            }
        });
        JPanel panelReportes = new JPanel(new BorderLayout(0, 8));
        panelReportes.add(new JScrollPane(tablaReportes), BorderLayout.CENTER);
        JButton abrir = new BotonColoreado();
        estiloBoton(abrir, "Abrir reporte en el formulario", TEAL);
        abrir.addActionListener(e -> abrirReporteElegido());
        JPanel pie = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JLabel nota = new JLabel("Doble clic para abrir. Solo aparecen los reportes que usted puede ver.");
        nota.setForeground(GRIS);
        pie.add(nota);
        pie.add(abrir);
        panelReportes.add(pie, BorderLayout.SOUTH);
        if (!modoSecretaria) {
            pestanas.addTab("Reportes", panelReportes);
        }

        panel.add(pestanas, BorderLayout.CENTER);
        derecha.add(panel, "paciente");
        tarjetas.show(derecha, "vacio");
        return derecha;
    }

    private static void estiloBoton(JButton b, String texto, Color color) {
        b.setText(texto);
        b.setBackground(color);
        b.setBorderPainted(false);
        b.setContentAreaFilled(false);
        b.setMargin(new Insets(6, 12, 6, 12));
    }

    // -----------------------------------------------------------------
    // Lista de la izquierda
    // -----------------------------------------------------------------

    /**
     * La lista de la izquierda cuando no hay búsqueda: la secretaria ve sus
     * documentos recientes; el doctor, "Nuevos" o "Recientes (7 días)" según
     * el botón elegido.
     */
    private void cargarPacientesConNuevos() {
        final boolean recientes = !modoSecretaria && botonRecientes.isSelected();
        final int numero = ++listaActual;
        tituloLista.setText(modoSecretaria ? "Documentos subidos recientemente"
                : recientes ? "Cambios de los últimos 7 días" : "Pacientes con documentos nuevos");
        if (recientes) modeloLista.clear();
        new SwingWorker<List<?>, Void>() {
            @Override
            protected List<?> doInBackground() throws Exception {
                if (modoSecretaria) return DocumentosPacienteClient.pacientesRecientes(sesion);
                if (recientes) return DocumentosPacienteClient.pacientesRecientesDelDoctor(sesion, 7);
                return DocumentosPacienteClient.pacientesConNuevos(sesion);
            }

            @Override
            protected void done() {
                if (numero != listaActual) return; //el doctor ya cambió de lista
                if (!campoBusqueda.getText().trim().isEmpty()) return; //ya está buscando otra cosa
                modeloLista.clear();
                try {
                    List<?> l = get();
                    l.forEach(modeloLista::addElement);
                    if (l.isEmpty()) tituloLista.setText(modoSecretaria ? "Todavía no hay documentos subidos"
                            : recientes ? "Sin cambios en los últimos 7 días" : "No hay documentos nuevos");
                } catch (Exception e) {
                    tituloLista.setText(modoSecretaria || recientes ? "No se pudieron cargar los recientes" : "No se pudieron cargar los nuevos");
                }
            }
        }.execute();
    }

    /** "hoy 10:30 AM", "ayer 4:15 PM" o "lun. 28/11". */
    private static String cuandoLegible(java.time.OffsetDateTime momento) {
        if (momento == null) return "";
        java.time.ZonedDateTime local = momento.atZoneSameInstant(java.time.ZoneId.systemDefault());
        LocalDate dia = local.toLocalDate();
        LocalDate hoy = LocalDate.now();
        String hora = local.format(DateTimeFormatter.ofPattern("h:mm a"));
        if (dia.equals(hoy)) return "hoy " + hora;
        if (dia.equals(hoy.minusDays(1))) return "ayer " + hora;
        return local.format(DateTimeFormatter.ofPattern("EEE d/MM", Locale.of("es")));
    }

    private void buscar() {
        String texto = campoBusqueda.getText().trim();
        int numero = ++busquedaActual;
        if (texto.isEmpty()) {
            cargarPacientesConNuevos();
            return;
        }
        if (texto.length() < 2) {
            return;
        }
        tituloLista.setText("Buscando...");
        new SwingWorker<List<Paciente>, Void>() {
            @Override
            protected List<Paciente> doInBackground() throws Exception {
                return PacientesClient.buscar(sesion, texto);
            }

            @Override
            protected void done() {
                if (numero != busquedaActual) return;
                modeloLista.clear();
                try {
                    List<Paciente> l = get();
                    l.forEach(modeloLista::addElement);
                    tituloLista.setText(l.isEmpty() ? "Ningún paciente encontrado" : "Resultados");
                } catch (Exception e) {
                    tituloLista.setText("Error al buscar");
                }
            }
        }.execute();
    }

    // -----------------------------------------------------------------
    // Paciente
    // -----------------------------------------------------------------

    public void abrirPaciente(Paciente p) {
        if (paciente != null && paciente.id.equals(p.id)) {
            return;
        }
        paciente = p;
        archivos.clear();
        nombrePaciente.setText(p.nombre);
        documentoPaciente.setText(p.documento.isEmpty() ? "Sin documento"
                : Documento.etiqueta(p.tipoDocumento) + ": " + Documento.paraMostrar(p.tipoDocumento, p.documento));
        tarjetas.show(derecha, "paciente");
        recargar();
    }

    /** Vuelve a leer documentos y reportes del paciente actual. */
    private void recargar() {
        if (paciente == null) return;
        final Paciente p = paciente;
        final int numero = ++cargaActual;
        listaDocumentos.removeAll();
        listaDocumentos.add(mensaje("Cargando..."));
        listaDocumentos.revalidate();
        listaDocumentos.repaint();
        botonPdf.setEnabled(false);
        botonRevisarTodo.setVisible(false);

        new SwingWorker<Void, Void>() {
            List<DocumentoPaciente> docs;
            List<DocumentosPacienteClient.ReporteDelPaciente> reps;

            @Override
            protected Void doInBackground() throws Exception {
                docs = DocumentosPacienteClient.listar(sesion, p.id);
                //la secretaria no tiene acceso a reportes: ni se piden
                reps = modoSecretaria ? new ArrayList<>() : DocumentosPacienteClient.reportesDelPaciente(sesion, p.id);
                Set<String> ids = new HashSet<>();
                docs.forEach(d -> { ids.add(d.subidoPor); ids.add(d.doctorId); });
                reps.forEach(r -> ids.add(r.doctorId));
                ids.removeAll(nombres.keySet());
                try {
                    nombres.putAll(DocumentosPacienteClient.nombresDePerfiles(sesion, ids));
                } catch (Exception ignored) {
                    //sin nombres se muestra igual
                }
                return null;
            }

            @Override
            protected void done() {
                if (numero != cargaActual) return;
                try {
                    get();
                    documentos = docs;
                    reportes = reps;
                    mostrarDocumentos();
                    mostrarReportes();
                    botonPdf.setEnabled(true);
                    cargarMiniaturas(numero);
                } catch (Exception e) {
                    listaDocumentos.removeAll();
                    listaDocumentos.add(mensaje("No se pudo cargar: " + causa(e)));
                    listaDocumentos.revalidate();
                }
            }
        }.execute();
    }

    private void mostrarDocumentos() {
        listaDocumentos.removeAll();
        if (documentos.isEmpty()) {
            listaDocumentos.add(mensaje("Este paciente no tiene documentos subidos."));
        }
        for (DocumentoPaciente d : documentos) {
            listaDocumentos.add(new TarjetaDocumento(d));
            listaDocumentos.add(Box.createVerticalStrut(8));
        }
        int nuevos = documentosNuevosMios().size();
        pestanas.setTitleAt(0, "Documentos (" + documentos.size() + ")" + (nuevos > 0 ? " · " + nuevos + " nuevos" : ""));
        botonRevisarTodo.setVisible(nuevos > 0);
        listaDocumentos.revalidate();
        listaDocumentos.repaint();
    }

    private void mostrarReportes() {
        if (modoSecretaria) return; //no hay pestaña de reportes
        modeloReportes.setRowCount(0);
        for (DocumentosPacienteClient.ReporteDelPaciente r : reportes) {
            String fecha = r.fechaDate != null ? r.fechaDate.format(DMY) : r.fecha;
            modeloReportes.addRow(new Object[]{fecha, r.procedimiento.isBlank() ? "Reporte quirúrgico" : r.procedimiento,
                    nombres.getOrDefault(r.doctorId, "")});
        }
        pestanas.setTitleAt(1, "Reportes (" + reportes.size() + ")");
    }

    private List<DocumentoPaciente> documentosNuevosMios() {
        List<DocumentoPaciente> l = new ArrayList<>();
        for (DocumentoPaciente d : documentos) {
            if (d.esNuevoPara(sesion.userId)) l.add(d);
        }
        return l;
    }

    /** Descarga en segundo plano la primera imagen de cada documento para la miniatura. */
    private void cargarMiniaturas(int numero) {
        List<DocumentoPaciente> copia = List.copyOf(documentos);
        new SwingWorker<Void, DocumentoPaciente>() {
            @Override
            protected Void doInBackground() {
                for (DocumentoPaciente d : copia) {
                    if (numero != cargaActual || !isDisplayable()) return null;
                    for (DocumentoPaciente.Archivo a : d.archivos) {
                        if (a.esPdf()) continue;
                        try {
                            archivos.computeIfAbsent(a.storagePath, k -> {
                                try {
                                    return DocumentosPacienteClient.descargar(sesion, k);
                                } catch (Exception e) {
                                    throw new RuntimeException(e);
                                }
                            });
                            publish(d);
                        } catch (Exception ignored) {
                        }
                        break; //solo la primera imagen
                    }
                }
                return null;
            }

            @Override
            protected void process(List<DocumentoPaciente> listos) {
                if (numero != cargaActual) return;
                for (Component c : listaDocumentos.getComponents()) {
                    if (c instanceof TarjetaDocumento t && listos.contains(t.doc)) {
                        t.ponerMiniatura();
                    }
                }
            }
        }.execute();
    }

    // -----------------------------------------------------------------
    // Acciones
    // -----------------------------------------------------------------

    private void verDocumento(DocumentoPaciente d) {
        JDialog progreso = DialogoProgreso.mostrar(this, "Abriendo " + d.titulo + "...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                descargarFaltantes(List.of(d), "Descargando página");
                return null;
            }

            @Override
            protected void done() {
                progreso.dispose();
                try {
                    get();
                } catch (Exception e) {
                    error("No se pudo abrir el documento: " + causa(e));
                    return;
                }
                VisorDocumento.mostrar(PanelExpediente.this, d, archivos);
                if (d.esNuevoPara(sesion.userId)) {
                    marcarRevisados(List.of(d));
                }
            }
        }.execute();
        progreso.setVisible(true);
    }

    private void marcarRevisados(List<DocumentoPaciente> docs) {
        if (docs.isEmpty()) return;
        List<String> ids = docs.stream().map(x -> x.id).toList();
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                DocumentosPacienteClient.marcarRevisados(sesion, ids);
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    recargar();
                    if (campoBusqueda.getText().trim().isEmpty()) cargarPacientesConNuevos();
                } catch (Exception e) {
                    error("No se pudo marcar como revisado: " + causa(e));
                }
            }
        }.execute();
    }

    private void borrarDocumento(DocumentoPaciente d) {
        int r = JOptionPane.showConfirmDialog(this,
                "¿Borrar \"" + d.titulo + "\" del expediente de " + paciente.nombre + "?\nNo se puede deshacer.",
                "Borrar documento", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (r != JOptionPane.YES_OPTION) return;
        JDialog progreso = DialogoProgreso.mostrar(this, "Borrando documento...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                DocumentosPacienteClient.borrar(sesion, d);
                return null;
            }

            @Override
            protected void done() {
                progreso.dispose();
                try {
                    get();
                    recargar();
                } catch (Exception e) {
                    error(causa(e));
                }
            }
        }.execute();
        progreso.setVisible(true);
    }

    private void abrirReporteElegido() {
        int fila = tablaReportes.getSelectedRow();
        if (fila < 0) {
            JOptionPane.showMessageDialog(this, "Elija un reporte de la lista.");
            return;
        }
        String id = reportes.get(tablaReportes.convertRowIndexToModel(fila)).id;
        Window ventana = SwingUtilities.getWindowAncestor(this);
        if (ventana != null) ventana.dispose();
        abrirReporte.accept(id);
    }

    private void generarPdf() {
        OpcionesPdf opciones = OpcionesPdf.preguntar(this, sesion, documentos, !reportes.isEmpty());
        if (opciones == null) return;

        JFileChooser selector = new JFileChooser();
        selector.setDialogTitle("Guardar PDF del expediente");
        //motivo_doctor_paciente_fecha.pdf, como en la app móvil. Fecha: la del estudio
        //si es un solo documento; si son varios, la de hoy.
        LocalDate fechaNombre = opciones.documentos.size() == 1 ? opciones.documentos.get(0).fechaEstudio : null;
        String doctorNombre = opciones.doctorMarcaNombre;
        if (doctorNombre == null || doctorNombre.isBlank()) doctorNombre = nombres.get(opciones.doctorMarca);
        String nombre = NombreArchivo.pdf(opciones.motivo, doctorNombre, paciente.nombre, fechaNombre);
        selector.setSelectedFile(new File(nombre));
        if (selector.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File archivo = selector.getSelectedFile();
        if (!archivo.getName().toLowerCase().endsWith(".pdf")) {
            archivo = new File(archivo.getParentFile(), archivo.getName() + ".pdf");
        }
        if (archivo.exists() && JOptionPane.showConfirmDialog(this, "Ese archivo ya existe. ¿Reemplazarlo?",
                "Guardar", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        final File destino = archivo;
        final Paciente p = paciente;
        final List<DocumentosPacienteClient.ReporteDelPaciente> reps = opciones.incluirReportes ? reportes : null;

        JDialog progreso = DialogoProgreso.mostrar(this, "Generando el PDF del expediente...");
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                descargarFaltantes(opciones.documentos, "Descargando archivo");
                DialogoProgreso.avanzar(0, 1, "Cargando el membrete...");
                PdfExpedienteGenerator.Contenido c = new PdfExpedienteGenerator.Contenido();
                c.paciente = p;
                c.documentos = opciones.documentos;
                c.archivos = archivos;
                c.reportes = reps;
                c.nombres = nombres;
                c.generadoPor = sesion.nombre == null ? "" : sesion.nombre;
                try {
                    c.marca = ActivosAppClient.cargarMarca(sesion, opciones.doctorMarca);
                } catch (Exception e) {
                    c.marca = null; //sin membrete, pero el PDF sale igual
                }
                PdfExpedienteGenerator.generar(c, destino);
                return null;
            }

            @Override
            protected void done() {
                progreso.dispose();
                try {
                    get();
                } catch (Exception e) {
                    error("No se pudo generar el PDF: " + causa(e));
                    return;
                }
                try {
                    Desktop.getDesktop().open(destino);
                } catch (Exception e) {
                    JOptionPane.showMessageDialog(PanelExpediente.this, "PDF guardado en:\n" + destino.getAbsolutePath());
                }
            }
        }.execute();
        progreso.setVisible(true);
    }

    /** Descarga (con barra de progreso real) los archivos que todavía no están en memoria. */
    private void descargarFaltantes(List<DocumentoPaciente> docs, String texto) throws Exception {
        List<String> faltan = new ArrayList<>();
        for (DocumentoPaciente d : docs) {
            for (DocumentoPaciente.Archivo a : d.archivos) {
                if (!archivos.containsKey(a.storagePath)) faltan.add(a.storagePath);
            }
        }
        int n = faltan.size();
        for (int i = 0; i < n; i++) {
            DialogoProgreso.avanzar(i, n, texto + " " + (i + 1) + " de " + n);
            archivos.put(faltan.get(i), DocumentosPacienteClient.descargar(sesion, faltan.get(i)));
        }
        if (n > 0) DialogoProgreso.avanzar(n, n, "Listo");
    }

    // -----------------------------------------------------------------
    // Ayudas
    // -----------------------------------------------------------------

    private static JComponent mensaje(String texto) {
        JLabel l = new JLabel(texto);
        l.setForeground(GRIS);
        l.setBorder(new EmptyBorder(12, 4, 12, 4));
        return l;
    }

    private void error(String texto) {
        JOptionPane.showMessageDialog(this, texto, "Error", JOptionPane.ERROR_MESSAGE);
    }

    private static String causa(Throwable e) {
        while (e.getCause() != null && (e instanceof java.util.concurrent.ExecutionException || e instanceof RuntimeException)) {
            e = e.getCause();
        }
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    static String html(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // -----------------------------------------------------------------
    // Tarjeta de un documento
    // -----------------------------------------------------------------

    private class TarjetaDocumento extends JPanel {
        final DocumentoPaciente doc;
        private final JLabel miniatura = new JLabel("", SwingConstants.CENTER);

        TarjetaDocumento(DocumentoPaciente d) {
            super(new BorderLayout(12, 0));
            this.doc = d;
            setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(BORDE), new EmptyBorder(8, 8, 8, 8)));
            setBackground(Color.WHITE);
            setAlignmentX(LEFT_ALIGNMENT);

            miniatura.setPreferredSize(new Dimension(MINI_ANCHO, MINI_ALTO));
            miniatura.setOpaque(true);
            miniatura.setBackground(new Color(0xF0F2F5));
            miniatura.setForeground(GRIS);
            boolean soloPdf = d.archivos.stream().allMatch(DocumentoPaciente.Archivo::esPdf);
            miniatura.setText(soloPdf ? "PDF" : "...");
            miniatura.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            miniatura.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    verDocumento(doc);
                }
            });
            add(miniatura, BorderLayout.WEST);

            StringBuilder t = new StringBuilder("<html><b style='font-size:110%'>").append(html(d.titulo)).append("</b>");
            if (d.esNuevoPara(sesion.userId)) {
                t.append(" &nbsp;<b style='color:#E65100'>NUEVO</b>");
            }
            t.append("<br><span style='color:#616E7C'>");
            if (d.motivo != null) t.append("<b>").append(NombreArchivo.etiqueta(d.motivo)).append("</b> · ");
            t.append(d.tipoLegible()).append(" · ").append(d.resumenArchivos());
            if (d.fechaEstudio != null) t.append(" · Estudio del ").append(d.fechaEstudio.format(DMY));
            t.append("</span><br><span style='color:#616E7C'>Subido ");
            if (d.creadoEn != null) t.append("el ").append(d.creadoEn.atZoneSameInstant(java.time.ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy h:mm a")));
            String quien = nombres.get(d.subidoPor);
            if (quien != null && !quien.isBlank()) t.append(" por ").append(html(quien));
            String para = nombres.get(d.doctorId);
            if (d.doctorId != null && !d.doctorId.equals(sesion.userId)) {
                t.append(" · para ").append(para != null && !para.isBlank() ? html(para) : "otro doctor");
            }
            t.append("</span>");
            if (!d.descripcion.isBlank()) t.append("<br>").append(html(d.descripcion));
            t.append("</html>");
            JLabel textos = new JLabel(t.toString());
            textos.setVerticalAlignment(SwingConstants.TOP);
            add(textos, BorderLayout.CENTER);

            JPanel acciones = new JPanel(new GridLayout(0, 1, 0, 6));
            acciones.setOpaque(false);
            JButton ver = new BotonColoreado();
            estiloBoton(ver, "Ver", TEAL);
            ver.addActionListener(e -> verDocumento(doc));
            acciones.add(ver);
            if (d.esNuevoPara(sesion.userId)) {
                JButton revisado = new BotonColoreado();
                estiloBoton(revisado, "Marcar revisado", new Color(-7743138));
                revisado.addActionListener(e -> marcarRevisados(List.of(doc)));
                acciones.add(revisado);
            }
            //la secretaria ve aquí solo documentos de sus doctores (o subidos por ella),
            //y puede borrar cualquiera de ellos (borrar_documentos_secretaria.sql)
            if (sesion.esAdmin() || sesion.userId.equals(d.doctorId) || modoSecretaria) {
                JButton borrar = new BotonColoreado();
                estiloBoton(borrar, "Borrar", new Color(0xC62828));
                borrar.addActionListener(e -> borrarDocumento(doc));
                acciones.add(borrar);
            }
            JPanel envoltura = new JPanel(new BorderLayout());
            envoltura.setOpaque(false);
            envoltura.add(acciones, BorderLayout.NORTH);
            //mismo ancho en todas las tarjetas, aunque cada una tenga botones distintos
            envoltura.setPreferredSize(new Dimension(150, acciones.getPreferredSize().height));
            add(envoltura, BorderLayout.EAST);

            setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(getPreferredSize().height, MINI_ALTO + 18)));
        }

        void ponerMiniatura() {
            for (DocumentoPaciente.Archivo a : doc.archivos) {
                if (a.esPdf()) continue;
                byte[] bytes = archivos.get(a.storagePath);
                if (bytes == null) return;
                try {
                    BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
                    if (img == null) return;
                    double escala = Math.min(MINI_ANCHO / (double) img.getWidth(), MINI_ALTO / (double) img.getHeight());
                    Image chica = img.getScaledInstance(Math.max(1, (int) (img.getWidth() * escala)),
                            Math.max(1, (int) (img.getHeight() * escala)), Image.SCALE_SMOOTH);
                    miniatura.setText("");
                    miniatura.setIcon(new ImageIcon(chica));
                } catch (Exception ignored) {
                }
                return;
            }
        }
    }
}
