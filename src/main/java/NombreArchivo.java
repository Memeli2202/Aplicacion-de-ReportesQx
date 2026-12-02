import java.time.LocalDate;
import java.time.format.DateTimeFormatter;


public final class NombreArchivo {

    public static final String CONSULTA = "consulta";
    public static final String HISTEROSCOPIA = "histeroscopia";
    public static final String PRUEBAS = "pruebas";

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter FECHA_FORMULARIO = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private NombreArchivo() {
    }

    /** "Consulta" / "Histeroscopia" para mostrar; "" si no tiene. */
    public static String etiqueta(String motivo) {
        if (HISTEROSCOPIA.equals(motivo)) return "Histeroscopia";
        if (CONSULTA.equals(motivo)) return "Consulta";
        return "";
    }

    /** El nombre completo con ".pdf". Fecha null = hoy. */
    public static String pdf(String motivo, String doctor, String paciente, LocalDate fecha) {
        String m = HISTEROSCOPIA.equals(motivo) ? HISTEROSCOPIA : CONSULTA;
        return m + "_" + parte(doctor, "doctor") + "_" + parte(paciente, "paciente") + "_"
                + (fecha == null ? LocalDate.now() : fecha).format(FECHA) + ".pdf";
    }

    /** Lee la fecha del formulario (dd/mm/aaaa). null si está vacía o no se entiende. */
    public static LocalDate fechaDelFormulario(String texto) {
        try {
            return texto == null || texto.isBlank() ? null : LocalDate.parse(texto.trim(), FECHA_FORMULARIO);
        } catch (Exception e) {
            return null;
        }
    }

    /** Quita lo que Windows o macOS no aceptan, y el "_" que separa las partes. */
    private static String parte(String texto, String siFalta) {
        String limpio = (texto == null ? "" : texto)
                .replaceAll("[\\\\/:*?\"<>|_\\p{Cntrl}]+", " ")
                .replaceAll("\\s+", " ")
                .trim()
                .replaceAll("^\\.+|\\.+$", "");
        return limpio.isEmpty() ? siFalta : limpio;
    }


}
