import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.function.Function;

/**
 * Consultas de los documentos de pacientes que suben las secretarias desde
 * la app móvil (ver add_secretarias.sql). Las políticas RLS deciden qué ve
 * cada quien: doctores y admins ven todos los documentos; cada doctor marca
 * como revisados y borra los que se subieron para él.
 *
 * Todas las llamadas son bloqueantes: úselas desde un SwingWorker.
 */
public class DocumentosPacienteClient {

    private static final String SUPABASE_URL = "https://hekiisuiehxoinqqieum.supabase.co";
    private static final String SUPABASE_PUBLISHABLE_KEY = "sb_publishable_cPrGduWF7C8Et4WOyCsJRA_4Cy2AtYt";
    private static final String BUCKET = "documentos-pacientes";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    /** Un reporte quirúrgico del paciente, para el historial. */
    public static final class ReporteDelPaciente {
        public final String id;
        public final String fecha;          //texto dd/mm/aaaa, como se imprimió
        public final LocalDate fechaDate;   //null en reportes viejos
        public final String procedimiento;
        public final String doctorId;

        public ReporteDelPaciente(String id, String fecha, LocalDate fechaDate, String procedimiento, String doctorId) {
            this.id = id;
            this.fecha = fecha;
            this.fechaDate = fechaDate;
            this.procedimiento = procedimiento;
            this.doctorId = doctorId;
        }
    }

    /** Un paciente con documentos sin revisar para el doctor actual. */
    public static final class PacienteConNuevos {
        public final Paciente paciente;
        public final int nuevos;

        public PacienteConNuevos(Paciente paciente, int nuevos) {
            this.paciente = paciente;
            this.nuevos = nuevos;
        }

        @Override
        public String toString() {
            return paciente.nombre + "  (" + nuevos + (nuevos == 1 ? " nuevo)" : " nuevos)");
        }
    }

    /** Un paciente del doctor con algún cambio reciente (pacientes_recientes.sql). */
    public static final class PacienteReciente {
        public final Paciente paciente;
        public final OffsetDateTime ultimoCambio;
        public final String motivo; //paciente_nuevo | paciente_editado | reporte | documento

        public PacienteReciente(Paciente paciente, OffsetDateTime ultimoCambio, String motivo) {
            this.paciente = paciente;
            this.ultimoCambio = ultimoCambio;
            this.motivo = motivo;
        }

        public String motivoLegible() {
            return switch (motivo == null ? "" : motivo) {
                case "paciente_nuevo" -> "Paciente nuevo";
                case "paciente_editado" -> "Datos editados";
                case "reporte" -> "Reporte guardado";
                case "documento" -> "Documento subido";
                default -> "Cambio";
            };
        }

        @Override
        public String toString() {
            return paciente.nombre + "  (" + motivoLegible() + ")";
        }
    }

    // -----------------------------------------------------------------
    // Lectura
    // -----------------------------------------------------------------

    /** Todos los documentos del paciente que el usuario puede ver, del más reciente al más viejo. */
    public static List<DocumentoPaciente> listar(SesionSupabase sesion, String pacienteId) throws IOException, InterruptedException {
        String consulta = "/rest/v1/documentos_paciente?paciente_id=eq." + pacienteId
                + "&select=*,documento_archivos(orden,storage_path,tipo_mime,bytes)"
                + "&order=created_at.desc&documento_archivos.order=orden.asc";
        JsonNode json = getJson(sesion, consulta, "Error al cargar los documentos del paciente");

        List<DocumentoPaciente> lista = new ArrayList<>();
        for (JsonNode fila : json) {
            List<DocumentoPaciente.Archivo> archivos = new ArrayList<>();
            for (JsonNode a : fila.path("documento_archivos")) {
                archivos.add(new DocumentoPaciente.Archivo(
                        a.path("orden").asInt(),
                        a.path("storage_path").asText(),
                        a.path("tipo_mime").asText(),
                        a.path("bytes").asLong(0)));
            }
            archivos.sort(Comparator.comparingInt(a -> a.orden));
            lista.add(new DocumentoPaciente(
                    fila.path("id").asText(),
                    fila.path("paciente_id").asText(),
                    texto(fila, "doctor_id"),
                    texto(fila, "tipo"),
                    texto(fila, "motivo"),
                    texto(fila, "titulo"),
                    fecha(fila, "fecha_estudio"),
                    texto(fila, "descripcion"),
                    texto(fila, "subido_por"),
                    momento(fila, "revisado_at"),
                    momento(fila, "created_at"),
                    archivos));
        }
        return lista;
    }

    /** Reportes del paciente que el usuario puede ver (los suyos; un admin, todos). */
    public static List<ReporteDelPaciente> reportesDelPaciente(SesionSupabase sesion, String pacienteId) throws IOException, InterruptedException {
        JsonNode json = getJson(sesion, "/rest/v1/reportes?paciente_id=eq." + pacienteId
                        + "&select=id,fecha,fecha_date,procedimiento,doctor_id&order=fecha_date.desc.nullslast,updated_at.desc",
                "Error al cargar los reportes del paciente");
        List<ReporteDelPaciente> lista = new ArrayList<>();
        for (JsonNode fila : json) {
            lista.add(new ReporteDelPaciente(
                    fila.path("id").asText(),
                    texto(fila, "fecha"),
                    fecha(fila, "fecha_date"),
                    texto(fila, "procedimiento"),
                    texto(fila, "doctor_id")));
        }
        return lista;
    }

    /** Cuántos documentos subidos para este doctor no ha revisado todavía. */
    public static int contarNuevos(SesionSupabase sesion) throws IOException, InterruptedException {
        HttpResponse<String> response = SupabaseReportesClient.enviarConReintento(sesion, token -> base(token,
                "/rest/v1/documentos_paciente?doctor_id=eq." + sesion.userId + "&revisado_at=is.null&select=id&limit=1")
                .header("Prefer", "count=exact")
                .GET()
                .build());
        comprobar(response, "Error al contar documentos nuevos");
        //Content-Range: 0-0/7  o  */0
        String rango = response.headers().firstValue("Content-Range").orElse("");
        int barra = rango.lastIndexOf('/');
        if (barra >= 0) {
            try {
                return Integer.parseInt(rango.substring(barra + 1).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return MAPPER.readTree(response.body()).size();
    }

    /** Pacientes con documentos sin revisar para este doctor, el más reciente primero. */
    public static List<PacienteConNuevos> pacientesConNuevos(SesionSupabase sesion) throws IOException, InterruptedException {
        JsonNode json = getJson(sesion, "/rest/v1/documentos_paciente?doctor_id=eq." + sesion.userId
                        + "&revisado_at=is.null&select=paciente_id,pacientes(id,nombre,documento,tipo_documento)"
                        + "&order=created_at.desc&limit=500",
                "Error al cargar los documentos nuevos");
        Map<String, Paciente> pacientes = new LinkedHashMap<>();
        Map<String, Integer> cuenta = new HashMap<>();
        for (JsonNode fila : json) {
            JsonNode p = fila.path("pacientes");
            if (p.isMissingNode() || p.isNull()) {
                continue;
            }
            String id = p.path("id").asText();
            pacientes.putIfAbsent(id, new Paciente(id, texto(p, "nombre"), texto(p, "documento"), texto(p, "tipo_documento")));
            cuenta.merge(id, 1, Integer::sum);
        }
        List<PacienteConNuevos> lista = new ArrayList<>();
        for (Paciente p : pacientes.values()) {
            lista.add(new PacienteConNuevos(p, cuenta.get(p.id)));
        }
        return lista;
    }

    /**
     * Para el doctor: sus pacientes con algún cambio en los últimos días
     * (ficha creada o editada, reporte guardado, documento subido para él),
     * el más reciente primero. Lo calcula la función pacientes_recientes()
     * de pacientes_recientes.sql, que respeta los permisos de cada tabla.
     */
    public static List<PacienteReciente> pacientesRecientesDelDoctor(SesionSupabase sesion, int dias) throws IOException, InterruptedException {
        JsonNode json = getJson(sesion, "/rest/v1/rpc/pacientes_recientes?p_dias=" + dias,
                "Error al cargar los pacientes recientes");
        List<PacienteReciente> lista = new ArrayList<>();
        for (JsonNode fila : json) {
            String id = fila.path("id").asText();
            lista.add(new PacienteReciente(
                    new Paciente(id, texto(fila, "nombre"), texto(fila, "documento"), texto(fila, "tipo_documento")),
                    momento(fila, "ultimo_cambio"),
                    texto(fila, "motivo")));
        }
        return lista;
    }

    /**
     * Para la secretaria: pacientes con documentos subidos recientemente (los
     * últimos 300 que puede ver, es decir, de sus doctores o subidos por
     * ella), el más reciente primero. "nuevos" es aquí cuántos documentos de
     * ese paciente hay entre esos recientes.
     */
    public static List<PacienteConNuevos> pacientesRecientes(SesionSupabase sesion) throws IOException, InterruptedException {
        JsonNode json = getJson(sesion, "/rest/v1/documentos_paciente?select=paciente_id,pacientes(id,nombre,documento,tipo_documento)"
                        + "&order=created_at.desc&limit=300",
                "Error al cargar los documentos recientes");
        Map<String, Paciente> pacientes = new LinkedHashMap<>();
        Map<String, Integer> cuenta = new HashMap<>();
        for (JsonNode fila : json) {
            JsonNode p = fila.path("pacientes");
            if (p.isMissingNode() || p.isNull()) {
                continue;
            }
            String id = p.path("id").asText();
            pacientes.putIfAbsent(id, new Paciente(id, texto(p, "nombre"), texto(p, "documento"), texto(p, "tipo_documento")));
            cuenta.merge(id, 1, Integer::sum);
        }
        List<PacienteConNuevos> lista = new ArrayList<>();
        for (Paciente p : pacientes.values()) {
            lista.add(new PacienteConNuevos(p, cuenta.get(p.id)));
            if (lista.size() >= 60) break;
        }
        return lista;
    }

    /**
     * Nombres de los perfiles que el usuario puede leer (el suyo, las
     * secretarias y, si es admin, todos). Los que no se pueden leer no salen.
     */
    public static Map<String, String> nombresDePerfiles(SesionSupabase sesion, Collection<String> ids) throws IOException, InterruptedException {
        Set<String> unicos = new TreeSet<>();
        for (String id : ids) {
            if (id != null && !id.isBlank()) {
                unicos.add(id);
            }
        }
        Map<String, String> nombres = new HashMap<>();
        if (unicos.isEmpty()) {
            return nombres;
        }
        JsonNode json = getJson(sesion, "/rest/v1/perfiles?select=id,nombre&id=in.(" + String.join(",", unicos) + ")",
                "Error al leer los nombres");
        for (JsonNode fila : json) {
            nombres.put(fila.path("id").asText(), texto(fila, "nombre"));
        }
        return nombres;
    }

    /** Descarga una página o PDF del bucket. */
    public static byte[] descargar(SesionSupabase sesion, String storagePath) throws IOException, InterruptedException {
        String ruta = "/storage/v1/object/" + BUCKET + "/" + codificarRuta(storagePath);
        Function<String, HttpRequest> construir = token -> base(token, ruta).GET().build();

        HttpResponse<byte[]> response = CLIENT.send(construir.apply(sesion.accessToken), HttpResponse.BodyHandlers.ofByteArray());
        if (tokenVencido(response) && SupabaseAuthClient.refrescarEnSitio(sesion)) {
            response = CLIENT.send(construir.apply(sesion.accessToken), HttpResponse.BodyHandlers.ofByteArray());
        }
        if (response.statusCode() >= 300) {
            throw new IOException("No se pudo descargar " + storagePath + " ("
                    + response.statusCode() + "): " + new String(response.body(), StandardCharsets.UTF_8));
        }
        return response.body();
    }

    // -----------------------------------------------------------------
    // Cambios
    // -----------------------------------------------------------------

    /** Marca como revisados los documentos indicados (solo cambia los que son de este doctor). */
    public static void marcarRevisados(SesionSupabase sesion, Collection<String> documentoIds) throws IOException, InterruptedException {
        if (documentoIds.isEmpty()) {
            return;
        }
        ObjectNode cuerpo = MAPPER.createObjectNode();
        cuerpo.put("revisado_at", OffsetDateTime.now().toString());
        String json = MAPPER.writeValueAsString(cuerpo);
        HttpResponse<String> response = SupabaseReportesClient.enviarConReintento(sesion, token -> base(token,
                "/rest/v1/documentos_paciente?id=in.(" + String.join(",", documentoIds) + ")&revisado_at=is.null")
                .header("Content-Type", "application/json")
                .header("Prefer", "return=minimal")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(json))
                .build());
        comprobar(response, "Error al marcar como revisado");
    }

    /**
     * Borra un documento: primero sus archivos de Storage, luego la fila.
     * Lanza un error si las políticas no lo permiten (no es de este doctor).
     */
    public static void borrar(SesionSupabase sesion, DocumentoPaciente doc) throws IOException, InterruptedException {
        //1) la fila: si RLS no deja borrarla, no se toca nada en Storage
        HttpResponse<String> response = SupabaseReportesClient.enviarConReintento(sesion, token -> base(token,
                "/rest/v1/documentos_paciente?id=eq." + doc.id)
                .header("Prefer", "return=representation")
                .DELETE()
                .build());
        comprobar(response, "Error al borrar el documento");
        if (MAPPER.readTree(response.body()).isEmpty()) {
            throw new IOException("No tiene permiso para borrar este documento.\n"
                    + "Lo pueden borrar el doctor para quien se subió, sus secretarias o un administrador.");
        }

        //2) los archivos
        if (!doc.archivos.isEmpty()) {
            ObjectNode cuerpo = MAPPER.createObjectNode();
            ArrayNode prefijos = cuerpo.putArray("prefixes");
            doc.archivos.forEach(a -> prefijos.add(a.storagePath));
            String json = MAPPER.writeValueAsString(cuerpo);
            HttpResponse<String> r = SupabaseReportesClient.enviarConReintento(sesion, token -> base(token,
                    "/storage/v1/object/" + BUCKET)
                    .header("Content-Type", "application/json")
                    .method("DELETE", HttpRequest.BodyPublishers.ofString(json))
                    .build());
            //si esto falla, la fila ya no existe: los archivos quedan huérfanos y
            //la consulta (d) de add_secretarias.sql los encuentra
            if (r.statusCode() >= 300) {
                System.err.println("Archivos no borrados de Storage: " + r.body());
            }
        }
    }

    // -----------------------------------------------------------------
    // Ayudas
    // -----------------------------------------------------------------

    private static HttpRequest.Builder base(String token, String rutaYConsulta) {
        return HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + rutaYConsulta))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(60));
    }

    private static JsonNode getJson(SesionSupabase sesion, String rutaYConsulta, String error) throws IOException, InterruptedException {
        HttpResponse<String> response = SupabaseReportesClient.enviarConReintento(sesion,
                token -> base(token, rutaYConsulta).GET().build());
        comprobar(response, error);
        return MAPPER.readTree(response.body());
    }

    private static void comprobar(HttpResponse<String> response, String mensaje) throws IOException {
        if (response.statusCode() >= 300) {
            throw new IOException(mensaje + " (" + response.statusCode() + "): " + response.body());
        }
    }

    /** Storage responde 400/403 con "jwt expired" cuando el token venció. */
    private static boolean tokenVencido(HttpResponse<byte[]> response) {
        if (response.statusCode() == 401) {
            return true;
        }
        if (response.statusCode() == 400 || response.statusCode() == 403) {
            String cuerpo = new String(response.body(), StandardCharsets.UTF_8).toLowerCase();
            return cuerpo.contains("exp") || cuerpo.contains("jwt");
        }
        return false;
    }

    /** Codifica cada parte de la ruta, dejando las barras. */
    private static String codificarRuta(String ruta) {
        StringBuilder sb = new StringBuilder();
        for (String parte : ruta.split("/")) {
            if (!sb.isEmpty()) {
                sb.append('/');
            }
            sb.append(URLEncoder.encode(parte, StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return sb.toString();
    }

    private static String texto(JsonNode fila, String campo) {
        JsonNode n = fila.get(campo);
        return n == null || n.isNull() ? "" : n.asText();
    }

    private static LocalDate fecha(JsonNode fila, String campo) {
        String t = texto(fila, campo);
        if (t.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(t.substring(0, Math.min(10, t.length())));
        } catch (Exception e) {
            return null;
        }
    }

    private static OffsetDateTime momento(JsonNode fila, String campo) {
        String t = texto(fila, campo);
        if (t.isEmpty()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(t);
        } catch (Exception e) {
            return null;
        }
    }
}
