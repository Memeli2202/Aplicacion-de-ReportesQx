import javax.swing.*;
import java.awt.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * El botón "Expedientes" de la barra principal, con el aviso de documentos
 * nuevos: "Expedientes (3 nuevos)". El número se actualiza al iniciar, cada
 * 5 minutos y al cerrar el expediente.
 *
 * Vive en su propia clase para que ReportBuilder solo necesite una línea.
 */
public final class AccesoExpediente {

    private static final int MINUTOS_ACTUALIZAR = 5;
    private static final Color TEAL = new Color(-16732991); //el mismo de los otros botones

    private AccesoExpediente() {
    }

    /**
     * @param barra          la barra de herramientas principal
     * @param posicion       dónde poner el botón dentro de la barra
     * @param sesion         la sesión actual
     * @param pacienteActual el paciente del reporte abierto (o null), para abrir su expediente directo
     * @param abrirReporte   abre un reporte (por id) en el formulario
     */
    public static void instalar(JToolBar barra, int posicion, SesionSupabase sesion,
                                Supplier<Paciente> pacienteActual, Consumer<String> abrirReporte) {
        BotonColoreado boton = new BotonColoreado();
        boton.setBackground(TEAL);
        boton.setBorderPainted(false);
        boton.setContentAreaFilled(false);
        boton.setText("Expedientes");
        boton.setToolTipText("Documentos que suben las secretarias y reportes de cada paciente");

        int i = Math.min(Math.max(posicion, 0), barra.getComponentCount());
        barra.add(boton, i);
        barra.add(new JToolBar.Separator(), i + 1);
        barra.revalidate();

        Runnable actualizar = () -> contarNuevos(boton, sesion);
        boton.addActionListener(e -> {
            DialogoExpediente.mostrar(barra, sesion, pacienteActual.get(), abrirReporte);
            actualizar.run(); //el diálogo es modal: aquí ya se cerró
        });

        actualizar.run();
        Timer temporizador = new Timer(MINUTOS_ACTUALIZAR * 60 * 1000, e -> actualizar.run());
        temporizador.start();
    }

    private static void contarNuevos(BotonColoreado boton, SesionSupabase sesion) {
        new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                return DocumentosPacienteClient.contarNuevos(sesion);
            }

            @Override
            protected void done() {
                try {
                    int n = get();
                    boton.setText(n > 0
                            ? "<html>Expedientes <b style='color:#E65100'>(" + n + (n == 1 ? " nuevo" : " nuevos") + ")</b></html>"
                            : "Expedientes");
                } catch (Exception ignored) {
                    //sin internet o sin la tabla todavía: el botón queda sin número
                }
            }
        }.execute();
    }
}
