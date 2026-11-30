import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;


public class SupabaseReportesClient {
    private static final String SUPABASE_URL = "https://hekiisuiehxoinqqieum.supabase.co";
    private static final String SUPABASE_PUBLISHABLE_KEY = "sb_publishable_cPrGduWF7C8Et4WOyCsJRA_4Cy2AtYt";
    private static final String BUCKET = "imagenes-reportes";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();

    public static class ResumenBorrador {
        public final String id;
        public final String nombre;
        public final String cedula;
        public final String fecha;
        public final String estado;
        public final LocalDate fechaDate; //null for old reports saved before fecha_date existed, or if unparseable
        public final String doctorId;

        public ResumenBorrador(String id, String nombre, String cedula, String fecha, String estado, LocalDate fechaDate, String doctorId) {
            this.id = id;
            this.nombre = nombre;
            this.cedula = cedula;
            this.fecha = fecha;
            this.estado = estado;
            this.fechaDate = fechaDate;
            this.doctorId = doctorId;
        }

        @Override
        public String toString() {
            return nombre + " - " + cedula + " (" + fecha + ") [" + estado + "]";
        }
    }

    public static class DoctorInfo {
        public final String id;
        public final String nombre;

        public DoctorInfo(String id, String nombre) {
            this.id = id;
            this.nombre = nombre;
        }

        @Override
        public String toString() {
            return nombre;
        }
    }

    public static class ResultadoCarga {
        public final Reporte reporte;
        public final List<DialogoImagenes.ImagenComentario> imagenes;

        public ResultadoCarga(Reporte reporte, List<DialogoImagenes.ImagenComentario> imagenes) {
            this.reporte = reporte;
            this.imagenes = imagenes;
        }
    }

    /**
     * Sends a request built from the session's current access token; if the
     * response indicates an expired JWT, refreshes the session in place and
     * retries once with the new token. Every API call in this class routes
     * through this (or its byte[] counterpart below) instead of sending
     * directly, so a long-running app session doesn't start failing once
     * the access token's ~1 hour lifetime runs out mid-use.
     */
    static HttpResponse<String> enviarConReintento(SesionSupabase sesion, Function<String, HttpRequest> construirRequest)
            throws IOException, InterruptedException {

        HttpRequest request = construirRequest.apply(sesion.accessToken);
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());

        if (tokenExpirado(response.statusCode(), response.body()) && SupabaseAuthClient.refrescarEnSitio(sesion)) {
            request = construirRequest.apply(sesion.accessToken);
            response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        }

        return response;
    }

    private static HttpResponse<byte[]> enviarConReintentoBytes(SesionSupabase sesion, Function<String, HttpRequest> construirRequest)
            throws IOException, InterruptedException {

        HttpRequest request = construirRequest.apply(sesion.accessToken);
        HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());

        if (response.statusCode() == 401 && SupabaseAuthClient.refrescarEnSitio(sesion)) {
            request = construirRequest.apply(sesion.accessToken);
            response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
        }

        return response;
    }

    private static boolean tokenExpirado(int statusCode, String body) {
        return statusCode == 401 || (body != null && body.contains("PGRST303"));
    }

    /**
     * Saves the report (insert if reporte.getId() is null, update otherwise)
     * and replaces all of its images. On a successful first save,
     * reporte.setId(...) is set so later saves update the same row.
     */
    public static void guardarReporte(SesionSupabase sesion, Reporte reporte, String estado,
                                      List<DialogoImagenes.ImagenComentario> imagenes) throws IOException, InterruptedException {

        ObjectNode cuerpo = MAPPER.createObjectNode();
        //an admin may have explicitly assigned/reassigned this report to a different doctor;
        //otherwise it belongs to whoever is actually saving it (the normal case)
        String doctorId = reporte.getDoctorId() != null ? reporte.getDoctorId() : sesion.userId;
        cuerpo.put("doctor_id", doctorId);

        //every report points to a patient by UID: the one picked in the form, or the existing /
        //newly created patient for the typed document (cedula or passport)
        Paciente paciente = PacientesClient.asegurarPaciente(sesion, reporte);
        reporte.setPaciente(paciente);
        if (paciente != null) {
            cuerpo.put("paciente_id", paciente.id);
        }
        cuerpo.put("estado", estado);
        cuerpo.put("fecha", reporte.getFecha());
        cuerpo.put("nombre", reporte.getNombre());
        cuerpo.put("edad", reporte.getEdad());
        //stored without dashes (cedula = 11 digits, passport = letters+digits); formatted again when shown
        cuerpo.put("tipo_documento", reporte.getTipoDocumento());
        cuerpo.put("cedula", Documento.paraGuardar(reporte.getTipoDocumento(), reporte.getCedula()));
        cuerpo.put("ars", reporte.getArs());
        cuerpo.put("procedimiento", reporte.getProcedimiento());
        cuerpo.put("enzian_p", reporte.getEnzianP());
        cuerpo.put("enzian_o", reporte.getEnzianO());
        cuerpo.put("enzian_o2", reporte.getEnzianO2());
        cuerpo.put("enzian_t", reporte.getEnzianT());
        cuerpo.put("enzian_t2", reporte.getEnzianT2());
        cuerpo.put("enzian_a", reporte.getEnzianA());
        cuerpo.put("enzian_b", reporte.getEnzianB());
        cuerpo.put("enzian_b2", reporte.getEnzianB2());
        cuerpo.put("enzian_c", reporte.getEnzianC());
        cuerpo.put("enzian_f", reporte.getEnzianF());
        cuerpo.put("resumen_qx", reporte.getResumenQx());
        cuerpo.put("post_qx", reporte.getPostQx());

        //fecha_date is the real, filterable date - parsed from the dd/mm/yyyy display value.
        //left null (omitted) if it doesn't parse, e.g. an old free-text value never corrected
        //through the calendar picker - doesn't block saving the rest of the report either way.
        LocalDate fechaParseada = SelectorFecha.parsear(reporte.getFecha());
        if (fechaParseada != null) {
            cuerpo.put("fecha_date", fechaParseada.toString()); //ISO yyyy-MM-dd, what Postgres expects
        }

        String id = reporte.getId();
        if (id == null) {
            id = insertarReporte(sesion, cuerpo);
            reporte.setId(id);
        } else {
            actualizarReporte(sesion, id, cuerpo);
        }

        reemplazarImagenes(sesion, id, doctorId, imagenes);
    }

    private static String insertarReporte(SesionSupabase sesion, ObjectNode cuerpo) throws IOException, InterruptedException {
        String cuerpoJson = MAPPER.writeValueAsString(cuerpo);

        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reportes"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .header("Prefer", "return=representation")
                .POST(HttpRequest.BodyPublishers.ofString(cuerpoJson))
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al guardar el reporte: " + response.body());
        }
        JsonNode json = MAPPER.readTree(response.body());
        return json.get(0).get("id").asText();
    }

    private static void actualizarReporte(SesionSupabase sesion, String id, ObjectNode cuerpo) throws IOException, InterruptedException {
        String cuerpoJson = MAPPER.writeValueAsString(cuerpo);

        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reportes?id=eq." + id))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(cuerpoJson))
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al actualizar el reporte: " + response.body());
        }
    }

    /**
     * Replaces every image for this report: deletes the old rows + storage
     * files first, then re-uploads the current set. Simple and always
     * correct, at the cost of re-uploading unchanged images on every save.
     */
    private static void reemplazarImagenes(SesionSupabase sesion, String reporteId, String doctorId, List<DialogoImagenes.ImagenComentario> imagenes)
            throws IOException, InterruptedException {

        eliminarImagenesExistentes(sesion, reporteId);

        int orden = 1;
        int totalImagenes = imagenes.size();
        DialogoProgreso.avanzar(0, totalImagenes, "Subiendo imagen 1 de " + totalImagenes);
        for (DialogoImagenes.ImagenComentario ic : imagenes) {
            //stored under the folder of the doctor the report BELONGS to, not whoever happens to be
            //saving it - the storage policy only lets a doctor read their own folder, so images saved
            //by an admin under the admin's folder were unreadable to the assigned doctor
            String path = doctorId + "/" + reporteId + "/" + orden + ".jpg";
            subirImagen(sesion, path, ic.getImagen());

            ObjectNode fila = MAPPER.createObjectNode();
            fila.put("reporte_id", reporteId);
            fila.put("orden", orden);
            fila.put("comentario", ic.getComentario());
            fila.put("storage_path", path);
            String filaJson = MAPPER.writeValueAsString(fila);

            HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                    .uri(URI.create(SUPABASE_URL + "/rest/v1/reporte_imagenes"))
                    .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(filaJson))
                    .build());

            if (response.statusCode() >= 300) {
                throw new IOException("Error al guardar imagen " + orden + ": " + response.body());
            }
            DialogoProgreso.avanzar(orden, totalImagenes, orden < totalImagenes
                    ? "Subiendo imagen " + (orden + 1) + " de " + totalImagenes
                    : "Imágenes guardadas");
            orden++;
        }
    }

    private static void eliminarImagenesExistentes(SesionSupabase sesion, String reporteId) throws IOException, InterruptedException {
        HttpResponse<String> respuestaConsulta = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reporte_imagenes?reporte_id=eq." + reporteId + "&select=storage_path"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        JsonNode filas = MAPPER.readTree(respuestaConsulta.body());

        if (filas.isArray() && !filas.isEmpty()) {
            List<String> rutas = new ArrayList<>();
            for (JsonNode fila : filas) {
                rutas.add(fila.get("storage_path").asText());
            }
            eliminarArchivosStorage(sesion, rutas);
        }

        enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reporte_imagenes?reporte_id=eq." + reporteId))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .DELETE()
                .build());
    }

    private static void eliminarArchivosStorage(SesionSupabase sesion, List<String> rutas) throws IOException, InterruptedException {
        ObjectNode cuerpo = MAPPER.createObjectNode();
        ArrayNode prefijos = cuerpo.putArray("prefixes");
        rutas.forEach(prefijos::add);
        String cuerpoJson = MAPPER.writeValueAsString(cuerpo);

        enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/storage/v1/object/" + BUCKET))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .method("DELETE", HttpRequest.BodyPublishers.ofString(cuerpoJson))
                .build());
    }

    private static void subirImagen(SesionSupabase sesion, String path, BufferedImage imagen) throws IOException, InterruptedException {
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        ImageIO.write(imagen, "jpg", os);
        byte[] bytes = os.toByteArray();

        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/storage/v1/object/" + BUCKET + "/" + path))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "image/jpeg")
                .POST(HttpRequest.BodyPublishers.ofByteArray(bytes))
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al subir imagen: " + response.body());
        }
    }

    /**
     * Fetches every doctor (perfiles.rol = 'doctor'), for populating the
     * admin-only assignment dropdown. Row Level Security on perfiles
     * already restricts this to admins in practice - a non-admin calling
     * this would only see their own row - but this is only ever called
     * from admin-only UI to begin with.
     */
    public static List<DoctorInfo> listarDoctores(SesionSupabase sesion) throws IOException, InterruptedException {
        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/perfiles?rol=eq.doctor&select=id,nombre&order=nombre.asc"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar la lista de doctores: " + response.body());
        }

        List<DoctorInfo> resultado = new ArrayList<>();
        JsonNode json = MAPPER.readTree(response.body());
        for (JsonNode fila : json) {
            resultado.add(new DoctorInfo(fila.get("id").asText(), texto(fila, "nombre")));
        }
        return resultado;
    }

    /**
     * Every profile regardless of role, for resolving "who is this report
     * assigned to" display names - a report's doctor_id can be an admin's
     * own id (the default when an admin creates one without reassigning),
     * not just an actual doctor's, so name lookups need this broader list.
     * The assignment dropdown itself still uses listarDoctores() above,
     * since you'd only ever want to assign a report TO a doctor.
     */
    public static List<DoctorInfo> listarTodosLosPerfiles(SesionSupabase sesion) throws IOException, InterruptedException {
        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/perfiles?select=id,nombre&order=nombre.asc"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar los perfiles: " + response.body());
        }

        List<DoctorInfo> resultado = new ArrayList<>();
        JsonNode json = MAPPER.readTree(response.body());
        for (JsonNode fila : json) {
            resultado.add(new DoctorInfo(fila.get("id").asText(), texto(fila, "nombre")));
        }
        return resultado;
    }

    public static List<ResumenBorrador> listarReportes(SesionSupabase sesion) throws IOException, InterruptedException {
        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reportes?select=id,nombre,cedula,fecha,estado,fecha_date,doctor_id&order=updated_at.desc"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar la lista de reportes: " + response.body());
        }

        List<ResumenBorrador> resultado = new ArrayList<>();
        JsonNode json = MAPPER.readTree(response.body());
        for (JsonNode fila : json) {
            LocalDate fechaDate = null;
            JsonNode fechaDateNode = fila.get("fecha_date");
            if (fechaDateNode != null && !fechaDateNode.isNull()) {
                try {
                    fechaDate = LocalDate.parse(fechaDateNode.asText());
                } catch (Exception ignored) {
                }
            }
            resultado.add(new ResumenBorrador(
                    fila.get("id").asText(),
                    texto(fila, "nombre"),
                    texto(fila, "cedula"),
                    texto(fila, "fecha"),
                    texto(fila, "estado"),
                    fechaDate,
                    texto(fila, "doctor_id")
            ));
        }
        return resultado;
    }

    /**
     * La ficha del paciente de un reporte. Si la consulta falla (sin red) o RLS
     * no deja verla, se arma una ficha con el UID y los datos copiados en el
     * reporte: lo que importa al volver a guardar es el UID, que no se pierde.
     */
    private static Paciente cargarPacienteDelReporte(SesionSupabase sesion, String pacienteId, Reporte reporte)
            throws InterruptedException {
        if (pacienteId == null || pacienteId.isEmpty()) {
            return null;
        }
        try {
            Paciente p = PacientesClient.obtener(sesion, pacienteId);
            if (p != null) {
                return p;
            }
        } catch (IOException e) {
            System.err.println("No se pudo cargar el paciente " + pacienteId + ": " + e.getMessage());
        }
        return new Paciente(pacienteId, reporte.getNombre(), reporte.getCedula(), reporte.getTipoDocumento());
    }

    public static ResultadoCarga cargarReporte(SesionSupabase sesion, String id) throws IOException, InterruptedException {
        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reportes?id=eq." + id + "&select=*"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar el reporte: " + response.body());
        }
        JsonNode filas = MAPPER.readTree(response.body());
        if (!filas.isArray() || filas.isEmpty()) {
            throw new IOException("Reporte no encontrado");
        }
        JsonNode fila = filas.get(0);

        Reporte reporte = new Reporte();
        reporte.setId(fila.get("id").asText());
        reporte.setDoctorId(texto(fila, "doctor_id"));
        reporte.setFecha(texto(fila, "fecha"));
        //the report's own copy of the patient data - exactly what was printed
        reporte.setNombre(texto(fila, "nombre"));
        reporte.setEdad(texto(fila, "edad"));
        reporte.setCedula(texto(fila, "cedula"));
        reporte.setTipoDocumento(texto(fila, "tipo_documento"));
        reporte.setArs(texto(fila, "ars"));
        reporte.setPaciente(cargarPacienteDelReporte(sesion, texto(fila, "paciente_id"), reporte));
        reporte.setProcedimiento(texto(fila, "procedimiento"));
        reporte.setEnzianP(texto(fila, "enzian_p"));
        reporte.setEnzianO(texto(fila, "enzian_o"));
        reporte.setEnzianO2(texto(fila, "enzian_o2"));
        reporte.setEnzianT(texto(fila, "enzian_t"));
        reporte.setEnzianT2(texto(fila, "enzian_t2"));
        reporte.setEnzianA(texto(fila, "enzian_a"));
        reporte.setEnzianB(texto(fila, "enzian_b"));
        reporte.setEnzianB2(texto(fila, "enzian_b2"));
        reporte.setEnzianC(texto(fila, "enzian_c"));
        reporte.setEnzianF(texto(fila, "enzian_f"));
        reporte.setResumenQx(texto(fila, "resumen_qx"));
        reporte.setPostQx(texto(fila, "post_qx"));

        List<DialogoImagenes.ImagenComentario> imagenes = cargarImagenesDeReporte(sesion, id);
        return new ResultadoCarga(reporte, imagenes);
    }

    private static List<DialogoImagenes.ImagenComentario> cargarImagenesDeReporte(SesionSupabase sesion, String reporteId)
            throws IOException, InterruptedException {

        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/reporte_imagenes?reporte_id=eq." + reporteId + "&select=orden,comentario,storage_path&order=orden.asc"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar las imágenes: " + response.body());
        }

        List<DialogoImagenes.ImagenComentario> resultado = new ArrayList<>();
        JsonNode filas = MAPPER.readTree(response.body());
        int totalImagenes = filas.size();
        int descargadas = 0;
        DialogoProgreso.avanzar(0, totalImagenes, "Descargando imagen 1 de " + totalImagenes);
        for (JsonNode fila : filas) {
            String path = fila.get("storage_path").asText();
            String comentario = texto(fila, "comentario");
            BufferedImage imagen = descargarImagen(sesion, path);
            descargadas++;
            DialogoProgreso.avanzar(descargadas, totalImagenes, descargadas < totalImagenes
                    ? "Descargando imagen " + (descargadas + 1) + " de " + totalImagenes
                    : "Imágenes listas");
            if (imagen != null) {
                resultado.add(new DialogoImagenes.ImagenComentario(imagen, comentario));
            }
        }
        return resultado;
    }

    private static BufferedImage descargarImagen(SesionSupabase sesion, String path) throws IOException, InterruptedException {
        HttpResponse<byte[]> response = enviarConReintentoBytes(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/storage/v1/object/" + BUCKET + "/" + path))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            return null; //skip a missing/failed image rather than failing the whole load
        }
        return ImageIO.read(new ByteArrayInputStream(response.body()));
    }

    private static String texto(JsonNode fila, String campo) {
        JsonNode valor = fila.get(campo);
        return (valor == null || valor.isNull()) ? "" : valor.asText();
    }
}