import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Un documento de un paciente subido desde la app móvil (tabla
 * documentos_paciente): una o varias fotos/páginas, o un PDF del laboratorio.
 */
public final class DocumentoPaciente {

    /** Una página o archivo del documento (tabla documento_archivos). */
    public static final class Archivo {
        public final int orden;
        public final String storagePath;   //bucket documentos-pacientes
        public final String tipoMime;      //image/jpeg, image/png o application/pdf
        public final long bytes;

        public Archivo(int orden, String storagePath, String tipoMime, long bytes) {
            this.orden = orden;
            this.storagePath = storagePath;
            this.tipoMime = tipoMime == null ? "" : tipoMime;
            this.bytes = bytes;
        }

        public boolean esPdf() {
            return "application/pdf".equals(tipoMime);
        }
    }

    public final String id;
    public final String pacienteId;
    public final String doctorId;          //para quién se subió
    public final String tipo;              //"imagen" (fotos) o "documento" (escaneos / PDF)
    public final String motivo;            //"consulta", "histeroscopia" o null (documentos viejos)
    public final String titulo;
    public final LocalDate fechaEstudio;   //null si no se indicó
    public final String descripcion;
    public final String subidoPor;
    public final OffsetDateTime revisadoEn; //null = el doctor no lo ha visto
    public final OffsetDateTime creadoEn;
    public final List<Archivo> archivos;   //en orden

    public DocumentoPaciente(String id, String pacienteId, String doctorId, String tipo, String titulo,
                             LocalDate fechaEstudio, String descripcion, String subidoPor,
                             OffsetDateTime revisadoEn, OffsetDateTime creadoEn, List<Archivo> archivos) {
        this(id, pacienteId, doctorId, tipo, null, titulo, fechaEstudio, descripcion, subidoPor, revisadoEn, creadoEn, archivos);
    }

    public DocumentoPaciente(String id, String pacienteId, String doctorId, String tipo, String motivo, String titulo,
                             LocalDate fechaEstudio, String descripcion, String subidoPor,
                             OffsetDateTime revisadoEn, OffsetDateTime creadoEn, List<Archivo> archivos) {
        this.id = id;
        this.motivo = NombreArchivo.CONSULTA.equals(motivo) || NombreArchivo.HISTEROSCOPIA.equals(motivo) ? motivo : null;
        this.pacienteId = pacienteId;
        this.doctorId = doctorId;
        this.tipo = tipo;
        this.titulo = titulo == null ? "" : titulo;
        this.fechaEstudio = fechaEstudio;
        this.descripcion = descripcion == null ? "" : descripcion;
        this.subidoPor = subidoPor;
        this.revisadoEn = revisadoEn;
        this.creadoEn = creadoEn;
        this.archivos = List.copyOf(archivos);
    }

    public boolean esNuevoPara(String doctorId) {
        return revisadoEn == null && this.doctorId != null && this.doctorId.equals(doctorId);
    }

    public String tipoLegible() {
        return "imagen".equals(tipo) ? "Fotos" : "Documento";
    }

    /** "1 página", "3 páginas", "PDF", "PDF + 2 fotos"... */
    public String resumenArchivos() {
        long pdfs = archivos.stream().filter(Archivo::esPdf).count();
        long imagenes = archivos.size() - pdfs;
        String img = imagenes == 1 ? "1 imagen" : imagenes + " imágenes";
        if (pdfs == 0) {
            return img;
        }
        String pdf = pdfs == 1 ? "PDF" : pdfs + " PDF";
        return imagenes == 0 ? pdf : pdf + " + " + img;
    }
}
