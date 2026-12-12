package ec.edu.uteq.presus.evaluacion;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;

final class PdfActa {
    private PdfActa() {}

    static byte[] crear(Acta acta, String observaciones) throws IOException {
        try (PDDocument documento = new PDDocument()) {
            PDPage pagina = new PDPage(PDRectangle.A4);
            documento.addPage(pagina);
            try (var lienzo = new PDPageContentStream(documento, pagina)) {
                texto(lienzo, 780, 11, true, "UTEQ    /    PREDEFENSA                                         VERSIÓN " + acta.version());
                texto(lienzo, 740, 22, true, "Acta de predefensa");
                texto(lienzo, 716, 10, false, "Expediente   " + acta.solicitudId());
                texto(lienzo, 698, 10, false, "Generada el " + acta.fechaGeneracion()
                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm XXX")));
                texto(lienzo, 652, 14, true, acta.estudiante().nombreCompleto());
                texto(lienzo, 631, 11, false, acta.estudiante().carrera());
                texto(lienzo, 611, 10, false, acta.estudiante().cedula() + "   /   " + acta.estudiante().correo());
                texto(lienzo, 568, 12, true, "Evaluaciones del tribunal");
                int y = 540;
                for (Evaluacion voto : acta.evaluaciones()) {
                    texto(lienzo, y, 10, false, "Docente   " + voto.docenteId() + "      Nota   " + voto.calificacion());
                    y -= 20;
                }
                texto(lienzo, 448, 11, false, "Promedio del tribunal (40 %)     " + acta.notaTribunal());
                texto(lienzo, 425, 11, false, "Nota de Titulación II (60 %)      " + acta.notaTitulacion());
                texto(lienzo, 390, 16, true, "Nota final     " + acta.notaFinal() + " / 10");
                texto(lienzo, 344, 12, true, "Observaciones");
                StringBuilder linea = new StringBuilder();
                y = 322;
                for (String palabra : observaciones.split("\\s+")) {
                    if (linea.length() + palabra.length() > 46 && !linea.isEmpty()) {
                        texto(lienzo, y, 10, false, linea.toString());
                        y -= 15;
                        linea.setLength(0);
                    }
                    while (palabra.length() > 46) {
                        texto(lienzo, y, 10, false, palabra.substring(0, 46));
                        palabra = palabra.substring(46);
                        y -= 15;
                    }
                    linea.append(palabra).append(' ');
                }
                texto(lienzo, y, 10, false, linea.toString());
                texto(lienzo, 45, 9, false, "Acta   " + acta.id() + "     /     " + acta.estado());
            }
            ByteArrayOutputStream salida = new ByteArrayOutputStream();
            documento.save(salida);
            return salida.toByteArray();
        }
    }

    private static void texto(PDPageContentStream lienzo, int altura, int tamano, boolean negrita,
                              String contenido) throws IOException {
        lienzo.beginText();
        lienzo.setFont(negrita ? PDType1Font.HELVETICA_BOLD : PDType1Font.HELVETICA, tamano);
        lienzo.newLineAtOffset(52, altura);
        lienzo.showText(contenido.replaceAll("[^\\x20-\\x7E\\u00A0-\\u00FF]", "?"));
        lienzo.endText();
    }
}
