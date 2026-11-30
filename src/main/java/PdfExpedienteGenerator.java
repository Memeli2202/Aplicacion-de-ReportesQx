import com.itextpdf.io.image.ImageData;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.geom.AffineTransform;
import com.itextpdf.kernel.geom.PageSize;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfPage;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.canvas.PdfCanvas;
import com.itextpdf.kernel.pdf.canvas.draw.SolidLine;
import com.itextpdf.kernel.pdf.event.AbstractPdfDocumentEvent;
import com.itextpdf.kernel.pdf.event.AbstractPdfDocumentEventHandler;
import com.itextpdf.kernel.pdf.event.PdfDocumentEvent;
import com.itextpdf.kernel.pdf.extgstate.PdfExtGState;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.borders.Border;
import com.itextpdf.layout.borders.SolidBorder;
import com.itextpdf.layout.element.*;
import com.itextpdf.layout.properties.AreaBreakType;
import com.itextpdf.layout.properties.HorizontalAlignment;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * El PDF del expediente de un paciente: sus datos, un índice, y cada
 * documento subido desde la app móvil (una imagen por página, a todo lo
 * ancho para que los resultados se lean) con la marca del doctor.
 *
 * Es un archivo aparte de PdfReportGenerator a propósito: el reporte
 * quirúrgico tiene una paginación muy afinada que no se toca. El encabezado
 * (logo, texto, marca de agua) se dibuja igual que en el reporte.
 *
 * Los PDF que mandó el laboratorio se insertan tal cual, cada uno después de
 * su página de título. Se hace en dos pasos: primero se arma el PDF propio
 * (anotando después de qué página va cada PDF externo) y luego se copian
 * todas las páginas en orden al archivo final.
 */
public class PdfExpedienteGenerator {

    private static final float LOGO_ANCHO = 200f;
    private static final float LOGO_OFFSET = 35f;
    private static final float HEADER_ALTO_APROX = 66f;
    private static final float MARGEN = 40f;
    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DeviceRgb GRIS = new DeviceRgb(0x61, 0x6E, 0x7C);

    /** Lo que va en el PDF. */
    public static final class Contenido {
        public Paciente paciente;
        public List<DocumentoPaciente> documentos = new ArrayList<>();
        /** storage_path -> bytes ya descargados. */
        public Map<String, byte[]> archivos = new HashMap<>();
        /** null = no incluir la lista de reportes. */
        public List<DocumentosPacienteClient.ReporteDelPaciente> reportes;
        /** id de perfil -> nombre, para "Subido por". */
        public Map<String, String> nombres = new HashMap<>();
        public ActivosAppClient.MarcaDoctor marca;
        public String generadoPor = "";
    }

    public static void generar(Contenido c, File destino) throws IOException {
        ActivosAppClient.MarcaDoctor marca = c.marca != null ? c.marca : ActivosAppClient.MarcaDoctor.vacia();

        //página (del PDF propio) después de la cual va cada PDF externo
        Map<Integer, List<byte[]>> insertarDespuesDe = new TreeMap<>();

        ByteArrayOutputStream propio = new ByteArrayOutputStream();
        PdfDocument pdf = new PdfDocument(new PdfWriter(propio));
        pdf.addEventHandler(PdfDocumentEvent.END_PAGE, new MarcasFijas(marca.logo, marca.marcaAgua));

        int totalImagenes = 0;
        for (DocumentoPaciente d : c.documentos) {
            for (DocumentoPaciente.Archivo a : d.archivos) {
                if (!a.esPdf()) totalImagenes++;
            }
        }
        int imagenHecha = 0;

        try (Document doc = new Document(pdf, PageSize.LETTER)) {
            doc.setMargins(MARGEN, MARGEN, MARGEN, MARGEN);
            encabezado(doc, marca);
            portada(doc, c);

            int numero = 1;
            for (DocumentoPaciente d : c.documentos) {
                doc.add(new AreaBreak(AreaBreakType.NEXT_PAGE));
                doc.add(tituloDocumento(numero, d, c.nombres));

                int pagina = 1;
                boolean primeraEnPagina = true;
                for (DocumentoPaciente.Archivo a : d.archivos) {
                    byte[] bytes = c.archivos.get(a.storagePath);
                    if (a.esPdf()) {
                        if (bytes == null) {
                            doc.add(aviso("No se pudo descargar el PDF " + pagina + " de este documento."));
                        } else {
                            if (primeraEnPagina) {
                                doc.add(aviso("Páginas del PDF original a continuación."));
                            }
                            insertarDespuesDe.computeIfAbsent(pdf.getNumberOfPages(), k -> new ArrayList<>()).add(bytes);
                            //lo que siga empieza después de las páginas insertadas
                            primeraEnPagina = false;
                        }
                    } else {
                        imagenHecha++;
                        DialogoProgreso.avanzar(imagenHecha, Math.max(totalImagenes, 1),
                                "Preparando imagen " + imagenHecha + " de " + totalImagenes);
                        if (!primeraEnPagina) {
                            doc.add(new AreaBreak(AreaBreakType.NEXT_PAGE));
                        }
                        if (bytes == null) {
                            doc.add(aviso("No se pudo descargar la imagen " + pagina + "."));
                        } else {
                            agregarImagen(doc, pdf, bytes, d.archivos.size() > 1 ? "Página " + pagina + " de " + d.archivos.size() : null);
                        }
                        primeraEnPagina = false;
                    }
                    pagina++;
                }
                numero++;
            }
        }

        //segundo paso: copiar todo en orden, metiendo los PDF externos
        try (PdfDocument propioLeido = new PdfDocument(new PdfReader(new ByteArrayInputStream(propio.toByteArray())));
             PdfDocument fin = new PdfDocument(new PdfWriter(destino.getAbsolutePath()))) {
            int paginas = propioLeido.getNumberOfPages();
            for (int i = 1; i <= paginas; i++) {
                propioLeido.copyPagesTo(i, i, fin);
                List<byte[]> externos = insertarDespuesDe.get(i);
                if (externos != null) {
                    for (byte[] externo : externos) {
                        copiarPdfExterno(externo, fin);
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------
    // Partes del documento
    // -----------------------------------------------------------------

    /** Logo + texto del doctor en la página 1, igual que en el reporte. */
    private static void encabezado(Document doc, ActivosAppClient.MarcaDoctor marca) {
        boolean hayTexto = !marca.nombre.isBlank() || !marca.encabezado.isEmpty();
        if (marca.logo != null) {
            float altoLogo = LOGO_ANCHO * marca.logo.getHeight() / marca.logo.getWidth();
            doc.add(new Div().setHeight(altoLogo + LOGO_OFFSET));
            doc.add(separador());
            if (hayTexto) {
                float xTexto = LOGO_ANCHO + LOGO_OFFSET + 30;
                float yTexto = (PageSize.LETTER.getHeight() - LOGO_OFFSET) - HEADER_ALTO_APROX - 10;
                Div bloque = bloqueEncabezado(marca);
                bloque.setFixedPosition(1, xTexto, yTexto, 280f);
                doc.add(bloque);
            }
        } else if (hayTexto) {
            doc.add(bloqueEncabezado(marca));
            doc.add(separador());
        }
    }

    private static void portada(Document doc, Contenido c) {
        doc.add(new Paragraph("Expediente del paciente").simulateBold().setFontSize(16)
                .setTextAlignment(TextAlignment.CENTER).setMarginTop(4));
        doc.add(new Paragraph(c.paciente.nombre).simulateBold().setFontSize(13).setMarginBottom(2));

        Table datos = new Table(UnitValue.createPercentArray(new float[]{14, 36, 14, 36})).useAllAvailableWidth();
        datos.addCell(etiqueta(Documento.etiqueta(c.paciente.tipoDocumento) + ":"));
        datos.addCell(celda(c.paciente.documento.isEmpty() ? "—" : Documento.paraMostrar(c.paciente.tipoDocumento, c.paciente.documento)));
        datos.addCell(etiqueta("Generado:"));
        datos.addCell(celda(LocalDate.now().format(DMY) + (c.generadoPor.isBlank() ? "" : " por " + c.generadoPor)));
        doc.add(datos);

        doc.add(tituloSeccion("Documentos incluidos (" + c.documentos.size() + ")"));
        if (c.documentos.isEmpty()) {
            doc.add(new Paragraph("Ninguno.").setFontColor(GRIS));
        } else {
            Table indice = new Table(UnitValue.createPercentArray(new float[]{5, 40, 16, 16, 23})).useAllAvailableWidth();
            for (String h : new String[]{"#", "Título", "Estudio", "Subido", "Contenido"}) {
                indice.addHeaderCell(new Cell().add(new Paragraph(h).simulateBold().setFontSize(9))
                        .setBorder(Border.NO_BORDER).setBorderBottom(new SolidBorder(ColorConstants.GRAY, 0.5f)));
            }
            int n = 1;
            for (DocumentoPaciente d : c.documentos) {
                indice.addCell(celdaChica(String.valueOf(n++)));
                indice.addCell(celdaChica(d.titulo));
                indice.addCell(celdaChica(d.fechaEstudio == null ? "—" : d.fechaEstudio.format(DMY)));
                indice.addCell(celdaChica(d.creadoEn == null ? "" : d.creadoEn.toLocalDate().format(DMY)));
                indice.addCell(celdaChica(d.resumenArchivos()));
            }
            doc.add(indice);
        }

        if (c.reportes != null) {
            doc.add(tituloSeccion("Reportes quirúrgicos (" + c.reportes.size() + ")"));
            if (c.reportes.isEmpty()) {
                doc.add(new Paragraph("Ninguno.").setFontColor(GRIS));
            } else {
                Table tabla = new Table(UnitValue.createPercentArray(new float[]{18, 82})).useAllAvailableWidth();
                for (DocumentosPacienteClient.ReporteDelPaciente r : c.reportes) {
                    String fecha = r.fechaDate != null ? r.fechaDate.format(DMY) : r.fecha;
                    tabla.addCell(celdaChica(fecha));
                    tabla.addCell(celdaChica(r.procedimiento.isBlank() ? "Reporte quirúrgico" : r.procedimiento));
                }
                doc.add(tabla);
            }
        }
    }

    private static Div tituloDocumento(int numero, DocumentoPaciente d, Map<String, String> nombres) {
        //siempre empieza en página nueva, así que no necesita KeepWithNext
        Div div = new Div().setKeepTogether(true);
        div.add(new Paragraph(numero + ". " + d.titulo).simulateBold().setFontSize(14)
                .setBorderBottom(new SolidBorder(ColorConstants.BLACK, 0.75f)).setPaddingBottom(4).setMarginBottom(4));

        List<String> partes = new ArrayList<>();
        if (d.fechaEstudio != null) partes.add("Estudio del " + d.fechaEstudio.format(DMY));
        if (d.creadoEn != null) partes.add("subido el " + d.creadoEn.toLocalDate().format(DMY));
        String quien = nombres.get(d.subidoPor);
        if (quien != null && !quien.isBlank()) partes.add("por " + quien);
        if (!partes.isEmpty()) {
            div.add(new Paragraph(String.join(", ", partes)).setFontSize(9).setFontColor(GRIS).setMargin(0));
        }
        if (!d.descripcion.isBlank()) {
            div.add(new Paragraph(d.descripcion).setFontSize(10).setMarginTop(4));
        }
        div.setMarginBottom(8);
        return div;
    }

    /** Una imagen lo más grande posible dentro del espacio que queda en la página. */
    private static void agregarImagen(Document doc, PdfDocument pdf, byte[] bytes, String pie) throws IOException {
        ImageData datos;
        try {
            datos = ImageDataFactory.create(bytes);
        } catch (Exception e) {
            doc.add(aviso("Esta imagen no se pudo leer."));
            return;
        }
        Rectangle area = doc.getRenderer().getCurrentArea().getBBox();
        //un poco de holgura: si la imagen no cupiera por un punto, iText la pasaría
        //sola a la página siguiente
        float altoPie = pie == null ? 0 : 18;
        float ancho = area.getWidth();
        float alto = Math.max(area.getHeight() - altoPie - 12, 120);

        Image img = new Image(datos).scaleToFit(ancho, alto).setHorizontalAlignment(HorizontalAlignment.CENTER);
        doc.add(img);
        if (pie != null) {
            doc.add(new Paragraph(pie).setFontSize(8).setFontColor(GRIS).setTextAlignment(TextAlignment.CENTER).setMargin(0));
        }
    }

    private static void copiarPdfExterno(byte[] bytes, PdfDocument fin) {
        try (PdfDocument externo = new PdfDocument(new PdfReader(new ByteArrayInputStream(bytes)))) {
            externo.copyPagesTo(1, externo.getNumberOfPages(), fin);
        } catch (Exception e) {
            //PDF dañado o protegido: una página que lo dice, en vez de fallar todo el expediente
            PdfPage pagina = fin.addNewPage(PageSize.LETTER);
            PdfCanvas canvas = new PdfCanvas(pagina);
            try {
                canvas.beginText()
                        .setFontAndSize(com.itextpdf.kernel.font.PdfFontFactory.createFont(), 12)
                        .moveText(MARGEN, PageSize.LETTER.getHeight() - 80)
                        .showText("Este PDF no se pudo incluir (dañado o protegido).")
                        .moveText(0, -18)
                        .showText("Ábralo desde el Expediente del paciente en Doctor Helper.")
                        .endText();
            } catch (IOException ignored) {
            }
        }
    }

    // -----------------------------------------------------------------
    // Estilos (los mismos que el reporte)
    // -----------------------------------------------------------------

    private static Div bloqueEncabezado(ActivosAppClient.MarcaDoctor marca) {
        Div bloque = new Div();
        if (!marca.nombre.isBlank()) {
            bloque.add(new Paragraph(marca.nombre).simulateBold().setFontSize(11).setMargin(0));
        }
        for (ActivosAppClient.LineaEncabezado linea : marca.encabezado) {
            Paragraph p = new Paragraph(linea.texto).setFontSize(9).setMargin(0);
            if (linea.negrita) {
                p.simulateBold();
            }
            bloque.add(p);
        }
        return bloque;
    }

    private static Paragraph tituloSeccion(String texto) {
        return new Paragraph(texto).simulateBold().setFontSize(13)
                .setBorderTop(new SolidBorder(ColorConstants.BLACK, 0.75f))
                .setPaddingTop(8f).setMarginTop(12f).setMarginBottom(4f)
                .setKeepWithNext(true);
    }

    private static LineSeparator separador() {
        SolidLine linea = new SolidLine(0.75f);
        linea.setColor(ColorConstants.BLACK);
        return new LineSeparator(linea).setMarginTop(4).setMarginBottom(4);
    }

    private static Paragraph aviso(String texto) {
        return new Paragraph(texto).setFontSize(10).setFontColor(GRIS).simulateItalic();
    }

    private static Cell etiqueta(String texto) {
        return new Cell().add(new Paragraph(texto).simulateBold().setMargin(0)).setBorder(Border.NO_BORDER).setPadding(1);
    }

    private static Cell celda(String texto) {
        return new Cell().add(new Paragraph(texto).setMargin(0)).setBorder(Border.NO_BORDER).setPadding(1);
    }

    private static Cell celdaChica(String texto) {
        return new Cell().add(new Paragraph(texto).setFontSize(9).setMargin(0)).setBorder(Border.NO_BORDER).setPadding(2);
    }

    /** Marca de agua en cada página propia y logo en la primera (copiado del reporte). */
    private static class MarcasFijas extends AbstractPdfDocumentEventHandler {
        private final ImageData logo;
        private final ImageData marcaAgua;

        MarcasFijas(ImageData logo, ImageData marcaAgua) {
            this.logo = logo;
            this.marcaAgua = marcaAgua;
        }

        @Override
        public void onAcceptedEvent(AbstractPdfDocumentEvent event) {
            PdfDocumentEvent docEvent = (PdfDocumentEvent) event;
            PdfDocument pdfDocument = docEvent.getDocument();
            PdfPage pdfPage = docEvent.getPage();
            Rectangle pageSize = pdfPage.getPageSize();
            PdfCanvas canvas = new PdfCanvas(pdfPage.newContentStreamBefore(), pdfPage.getResources(), pdfDocument);

            if (marcaAgua != null) {
                canvas.saveState();
                canvas.setExtGState(new PdfExtGState().setFillOpacity(0.12f));
                float centrox = pageSize.getWidth() / 2;
                float centroy = pageSize.getHeight() / 2;
                canvas.concatMatrix(AffineTransform.getRotateInstance(Math.toRadians(90), centrox, centroy));
                float ancho = pageSize.getWidth() * 0.75f;
                float alto = ancho * marcaAgua.getHeight() / marcaAgua.getWidth();
                canvas.addImageFittedIntoRectangle(marcaAgua,
                        new Rectangle((pageSize.getWidth() - ancho) / 2, (pageSize.getHeight() - alto) / 2, ancho, alto), false);
                canvas.restoreState();
            }

            if (logo != null && pdfDocument.getPageNumber(pdfPage) == 1) {
                float alto = LOGO_ANCHO * logo.getHeight() / logo.getWidth();
                float x = pageSize.getLeft() + LOGO_OFFSET;
                float y = pageSize.getTop() - alto - LOGO_OFFSET;
                canvas.addImageFittedIntoRectangle(logo, new Rectangle(x, y, LOGO_ANCHO, alto), false);

                float xLinea = x + LOGO_ANCHO + 11f;
                float yLineaTop = pageSize.getTop() - LOGO_OFFSET;
                float yLineaBottom = yLineaTop - Math.max(alto, HEADER_ALTO_APROX);
                canvas.saveState();
                canvas.setStrokeColor(ColorConstants.LIGHT_GRAY);
                canvas.setLineWidth(0.75f);
                canvas.moveTo(xLinea, yLineaTop);
                canvas.lineTo(xLinea, yLineaBottom);
                canvas.stroke();
                canvas.restoreState();
            }
        }
    }
}
