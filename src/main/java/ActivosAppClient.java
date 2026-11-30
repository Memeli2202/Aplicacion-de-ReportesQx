import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.itextpdf.io.image.ImageData;
import com.itextpdf.io.image.ImageDataFactory;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Carga la marca de UN doctor para el PDF: nombre, líneas del encabezado,
 * líneas de la firma (especialidades), y sus imágenes (logo, sello, marca
 * de agua) desde el bucket privado activos-app.
 *
 * Los datos viven en la tabla marca_doctor (ver marca_por_doctor.sql); las
 * imágenes en activos-app/{doctorId}/..., con la ruta guardada en la fila.
 * Las imágenes siguen fuera del repositorio público: nunca se empaquetan.
 *
 * Si el doctor no tiene fila en marca_doctor, la marca queda solo con su
 * nombre de perfiles y sin imágenes. Nunca se usa la marca de otro doctor.
 *
 * Usa URLs firmadas (POST /object/sign/... y luego GET) en vez del GET
 * autenticado directo. Empezó como un arreglo para un error de Storage en
 * Supabase que ya se resolvió; se deja así porque funciona bien.
 */
public class ActivosAppClient {

    private static final String SUPABASE_URL = "https://hekiisuiehxoinqqieum.supabase.co"; // <-- update this (same as the other Supabase clients)
    private static final String SUPABASE_PUBLISHABLE_KEY = "sb_publishable_cPrGduWF7C8Et4WOyCsJRA_4Cy2AtYt"; // <-- update this
    private static final String BUCKET = "activos-app";

    private static final HttpClient CLIENT = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Una línea del encabezado, con o sin negrita (p. ej. "Torre E 6to Piso" va en negrita). */
    public static class LineaEncabezado {
        public final String texto;
        public final boolean negrita;

        public LineaEncabezado(String texto, boolean negrita) {
            this.texto = texto;
            this.negrita = negrita;
        }
    }

    /** Todo lo que el PDF necesita de un doctor. Cualquier imagen puede ser null. */
    public static class MarcaDoctor {
        public final String doctorId;
        public final String nombre;
        public final List<LineaEncabezado> encabezado;
        public final List<String> firma;
        public final ImageData logo;
        public final ImageData sello;
        public final ImageData marcaAgua;
        //true si alguna imagen que el doctor SÍ tiene no se pudo descargar;
        //así el caché sabe que vale la pena intentarlo otra vez
        public final boolean incompleta;

        public MarcaDoctor(String doctorId, String nombre, List<LineaEncabezado> encabezado, List<String> firma,
                           ImageData logo, ImageData sello, ImageData marcaAgua, boolean incompleta) {
            this.doctorId = doctorId;
            this.nombre = nombre == null ? "" : nombre;
            this.encabezado = encabezado == null ? List.of() : encabezado;
            this.firma = firma == null ? List.of() : firma;
            this.logo = logo;
            this.sello = sello;
            this.marcaAgua = marcaAgua;
            this.incompleta = incompleta;
        }

        /** Marca vacía: el PDF sale sin encabezado, firma ni imágenes. */
        public static MarcaDoctor vacia() {
            return new MarcaDoctor(null, "", List.of(), List.of(), null, null, null, false);
        }
    }

    /** Un doctor que tiene marca configurada, para el selector de membrete del admin. */
    public static class OpcionMarca {
        public final String doctorId;
        public final String nombre;

        public OpcionMarca(String doctorId, String nombre) {
            this.doctorId = doctorId;
            this.nombre = nombre;
        }

        @Override
        public String toString() {
            return nombre;
        }
    }

    /**
     * Carga la marca del doctor indicado. Un error de red al leer la fila se
     * lanza (igual que antes con las imágenes); una imagen que no se pudo
     * descargar queda en null y la marca se marca como incompleta.
     */
    public static MarcaDoctor cargarMarca(SesionSupabase sesion, String doctorId) throws IOException, InterruptedException {
        if (doctorId == null || doctorId.isBlank()) {
            return MarcaDoctor.vacia();
        }

        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/marca_doctor?doctor_id=eq." + codificar(doctorId)
                        + "&select=nombre,lineas_encabezado,lineas_firma,logo_path,sello_path,marca_agua_path"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar la marca del doctor: " + response.body());
        }

        JsonNode filas = MAPPER.readTree(response.body());
        if (!filas.isArray() || filas.isEmpty()) {
            //sin marca configurada: solo el nombre del perfil, sin imágenes
            return new MarcaDoctor(doctorId, nombreDePerfil(sesion, doctorId), List.of(), List.of(), null, null, null, false);
        }

        JsonNode fila = filas.get(0);

        List<LineaEncabezado> encabezado = new ArrayList<>();
        JsonNode lineas = fila.get("lineas_encabezado");
        if (lineas != null && lineas.isArray()) {
            for (JsonNode linea : lineas) {
                String texto = linea.path("texto").asText("");
                if (!texto.isBlank()) {
                    encabezado.add(new LineaEncabezado(texto, linea.path("negrita").asBoolean(false)));
                }
            }
        }

        List<String> firma = new ArrayList<>();
        JsonNode lineasFirma = fila.get("lineas_firma");
        if (lineasFirma != null && lineasFirma.isArray()) {
            for (JsonNode linea : lineasFirma) {
                String texto = linea.asText("");
                if (!texto.isBlank()) {
                    firma.add(texto);
                }
            }
        }

        String logoPath = texto(fila, "logo_path");
        String selloPath = texto(fila, "sello_path");
        String marcaAguaPath = texto(fila, "marca_agua_path");

        ImageData logo = descargarImagen(sesion, logoPath);
        ImageData sello = descargarImagen(sesion, selloPath);
        ImageData marcaAgua = descargarImagen(sesion, marcaAguaPath);

        boolean incompleta = (logoPath != null && logo == null)
                || (selloPath != null && sello == null)
                || (marcaAguaPath != null && marcaAgua == null);

        return new MarcaDoctor(doctorId, texto(fila, "nombre"), encabezado, firma, logo, sello, marcaAgua, incompleta);
    }

    /**
     * Los doctores que tienen marca configurada, ordenados por nombre. Solo
     * tiene sentido para un admin: RLS le deja ver todas las filas, mientras
     * que un doctor solo vería la suya.
     */
    public static List<OpcionMarca> listarMarcas(SesionSupabase sesion) throws IOException, InterruptedException {
        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/marca_doctor?select=doctor_id,nombre&order=nombre.asc"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            throw new IOException("Error al cargar las marcas: " + response.body());
        }

        List<OpcionMarca> resultado = new ArrayList<>();
        for (JsonNode fila : MAPPER.readTree(response.body())) {
            resultado.add(new OpcionMarca(fila.get("doctor_id").asText(), texto(fila, "nombre")));
        }
        return resultado;
    }

    /** Nombre del doctor en perfiles, para la marca de respaldo. Vacío si no se puede leer. */
    private static String nombreDePerfil(SesionSupabase sesion, String doctorId) throws IOException, InterruptedException {
        if (doctorId.equals(sesion.userId) && sesion.nombre != null) {
            return sesion.nombre;
        }

        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/rest/v1/perfiles?id=eq." + codificar(doctorId) + "&select=nombre"))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build());

        if (response.statusCode() >= 300) {
            return "";
        }
        JsonNode filas = MAPPER.readTree(response.body());
        if (!filas.isArray() || filas.isEmpty()) {
            return "";
        }
        String nombre = texto(filas.get(0), "nombre");
        return nombre == null ? "" : nombre;
    }

    private static ImageData descargarImagen(SesionSupabase sesion, String ruta) throws IOException, InterruptedException {
        if (ruta == null) {
            return null;
        }

        String signedUrlPath = obtenerUrlFirmada(sesion, ruta);
        if (signedUrlPath == null) {
            return null;
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/storage/v1" + signedUrlPath))
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();

        HttpResponse<byte[]> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() >= 300) {
            return null;
        }
        try {
            return ImageDataFactory.create(response.body());
        } catch (RuntimeException e) {
            //archivo dañado o que no es una imagen: se trata como si faltara
            return null;
        }
    }

    private static String obtenerUrlFirmada(SesionSupabase sesion, String ruta) throws IOException, InterruptedException {
        HttpResponse<String> response = enviarConReintento(sesion, token -> HttpRequest.newBuilder()
                .uri(URI.create(SUPABASE_URL + "/storage/v1/object/sign/" + BUCKET + "/" + ruta))
                .header("apikey", SUPABASE_PUBLISHABLE_KEY)
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(20))
                .POST(HttpRequest.BodyPublishers.ofString("{\"expiresIn\": 3600}"))
                .build());

        if (response.statusCode() >= 300) {
            return null;
        }

        JsonNode json = MAPPER.readTree(response.body());
        return json.has("signedURL") ? json.get("signedURL").asText() : null;
    }

    /** Texto de un campo, o null si falta, es null o está en blanco. */
    private static String texto(JsonNode fila, String campo) {
        JsonNode valor = fila.get(campo);
        if (valor == null || valor.isNull()) {
            return null;
        }
        String texto = valor.asText();
        return texto.isBlank() ? null : texto;
    }

    private static String codificar(String valor) {
        return URLEncoder.encode(valor, StandardCharsets.UTF_8);
    }

    /**
     * Same retry-on-expired-token pattern as SupabaseReportesClient - see
     * that class for the full explanation.
     */
    private static HttpResponse<String> enviarConReintento(SesionSupabase sesion, java.util.function.Function<String, HttpRequest> construirRequest)
            throws IOException, InterruptedException {

        HttpRequest request = construirRequest.apply(sesion.accessToken);
        HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());

        boolean tokenExpirado = response.statusCode() == 401 || (response.body() != null && response.body().contains("PGRST303"));
        if (tokenExpirado && SupabaseAuthClient.refrescarEnSitio(sesion)) {
            request = construirRequest.apply(sesion.accessToken);
            response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        }

        return response;
    }
}
