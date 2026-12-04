package com.sigesmed.api.service.integracion;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Image;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.RecetaItem;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;

@Service
public class DocumentoExportService {
    private static final Color EMERALD = new Color(10, 77, 46);
    private static final Color GOLD = new Color(212, 175, 55);

    public byte[] generarTicketCitaPdf(Cita cita) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A5, 28, 28, 28, 28);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, EMERALD);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, GOLD);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.DARK_GRAY);
            Font valFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            doc.add(new Paragraph("POLICLÍNICO INFANTIL NUESTRA SEÑORA DEL SAGRADO CORAZÓN", subFont));
            doc.add(new Paragraph("TICKET DE ATENCIÓN · SIGESMED", titleFont));
            doc.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(2);
            table.setWidthPercentage(100);
            addRow(table, "Código de Cita", "#" + cita.getId(), labelFont, valFont);
            addRow(table, "Paciente", cita.getPaciente().getNombre() + " " + cita.getPaciente().getApellidoPaterno(), labelFont, valFont);
            addRow(table, "DNI", cita.getPaciente().getDni(), labelFont, valFont);
            String area = cita.getServicioComplementario() != null
                    ? cita.getServicioComplementario().getNombre()
                    : (cita.getEspecialidad() != null ? cita.getEspecialidad().getNombre() : "Consulta");
            addRow(table, "Atención", area, labelFont, valFont);
            if (cita.getHorario().getDoctor() != null) {
                addRow(table, "Profesional", cita.getHorario().getDoctor().getNombre(), labelFont, valFont);
            }
            addRow(table, "Fecha y Hora", cita.getHorario().getFecha() + " · " + cita.getHorario().getHora().toString().substring(0, 5), labelFont, valFont);
            addRow(table, "Estado", cita.getEstado().name(), labelFont, valFont);
            doc.add(table);

            byte[] qrBytes = generarQrPng("SIGESMED-CITA-" + cita.getId(), 150, 150);
            Image qrImg = Image.getInstance(qrBytes);
            qrImg.setAlignment(Element.ALIGN_CENTER);
            doc.add(new Paragraph(" "));
            doc.add(qrImg);

            Paragraph foot = new Paragraph("Presenta este ticket 15 minutos antes en recepción · San Gregorio, Ate",
                    FontFactory.getFont(FontFactory.HELVETICA, 8, Color.GRAY));
            foot.setAlignment(Element.ALIGN_CENTER);
            doc.add(foot);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar el ticket PDF.", ex);
        }
    }

    public byte[] generarRecetaPdf(Receta receta) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, EMERALD);
            Font subFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, GOLD);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.DARK_GRAY);
            Font valFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);

            doc.add(new Paragraph("POLICLÍNICO INFANTIL NUESTRA SEÑORA DEL SAGRADO CORAZÓN", subFont));
            doc.add(new Paragraph("RECETA MÉDICA #" + receta.getId(), titleFont));
            doc.add(new Paragraph("Paciente: " + receta.getPaciente().getNombre() + " " + receta.getPaciente().getApellidoPaterno()
                    + " (DNI " + receta.getPaciente().getDni() + ")", valFont));
            doc.add(new Paragraph("Médico: " + receta.getDoctor().getNombre() + " (" + receta.getDoctor().getCmp() + ")", valFont));
            if (receta.getDiagnostico() != null && !receta.getDiagnostico().isBlank()) {
                doc.add(new Paragraph("Diagnóstico: " + receta.getDiagnostico(), labelFont));
            }
            doc.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(new float[]{3f, 1.5f, 1.8f, 1.5f, 2.5f});
            table.setWidthPercentage(100);
            for (String h : List.of("Medicamento", "Dosis", "Frecuencia", "Duración", "Indicaciones")) {
                PdfPCell c = new PdfPCell(new Phrase(h, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, Color.WHITE)));
                c.setBackgroundColor(EMERALD);
                c.setPadding(6);
                table.addCell(c);
            }
            for (RecetaItem item : receta.getItems()) {
                table.addCell(new Phrase(item.getNombreMedicamento(), valFont));
                table.addCell(new Phrase(item.getDosis(), valFont));
                table.addCell(new Phrase(item.getFrecuencia(), valFont));
                table.addCell(new Phrase(item.getDuracion(), valFont));
                table.addCell(new Phrase(item.getIndicaciones() == null ? "—" : item.getIndicaciones(), valFont));
            }
            doc.add(table);

            if (receta.getIndicacionesGenerales() != null && !receta.getIndicacionesGenerales().isBlank()) {
                doc.add(new Paragraph(" "));
                doc.add(new Paragraph("Indicaciones generales: " + receta.getIndicacionesGenerales(), valFont));
            }

            byte[] qrBytes = generarQrPng("SIGESMED-RECETA-" + receta.getId(), 120, 120);
            Image qrImg = Image.getInstance(qrBytes);
            qrImg.setAlignment(Element.ALIGN_RIGHT);
            doc.add(qrImg);
            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar la receta PDF.", ex);
        }
    }

    public byte[] generarReporteCitasExcel(List<Cita> citas) {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(200); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.setCompressTempFiles(false);
            Sheet sheet = wb.createSheet("Citas SIGESMED");
            Row head = sheet.createRow(0);
            String[] cols = {"ID", "Fecha", "Hora", "Paciente", "DNI", "Atención", "Profesional", "Estado"};
            int[] widths = {10, 14, 10, 28, 12, 24, 28, 16};
            for (int i = 0; i < cols.length; i++) {
                head.createCell(i).setCellValue(cols[i]);
                sheet.setColumnWidth(i, widths[i] * 256);
            }
            int rowIdx = 1;
            for (Cita c : citas) {
                Row r = sheet.createRow(rowIdx++);
                r.createCell(0).setCellValue(c.getId());
                r.createCell(1).setCellValue(sanitizeExcelCell(c.getHorario().getFecha().toString()));
                r.createCell(2).setCellValue(sanitizeExcelCell(c.getHorario().getHora().toString().substring(0, 5)));
                r.createCell(3).setCellValue(sanitizeExcelCell(c.getPaciente().getNombre() + " " + c.getPaciente().getApellidoPaterno()));
                r.createCell(4).setCellValue(sanitizeExcelCell(c.getPaciente().getDni()));
                String area = c.getServicioComplementario() != null
                        ? c.getServicioComplementario().getNombre()
                        : (c.getEspecialidad() != null ? c.getEspecialidad().getNombre() : "—");
                r.createCell(5).setCellValue(sanitizeExcelCell(area));
                r.createCell(6).setCellValue(sanitizeExcelCell(
                        c.getHorario().getDoctor() != null ? c.getHorario().getDoctor().getNombre() : "Servicio"));
                r.createCell(7).setCellValue(sanitizeExcelCell(c.getEstado().name()));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar el reporte Excel.", ex);
        }
    }

    static String sanitizeExcelCell(String value) {
        if (value == null) return "";
        String trimmed = value.stripLeading();
        if (!trimmed.isEmpty()) {
            char first = trimmed.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@'
                    || value.charAt(0) == '\t' || value.charAt(0) == '\r') {
                return "'" + value;
            }
        }
        return value;
    }

    private void addRow(PdfPTable table, String k, String v, Font kf, Font vf) {
        PdfPCell c1 = new PdfPCell(new Phrase(k, kf));
        c1.setPadding(5);
        c1.setBackgroundColor(new Color(238, 244, 240));
        PdfPCell c2 = new PdfPCell(new Phrase(v, vf));
        c2.setPadding(5);
        table.addCell(c1);
        table.addCell(c2);
    }

    private byte[] generarQrPng(String content, int width, int height) throws Exception {
        BitMatrix matrix = new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, width, height);
        try (ByteArrayOutputStream png = new ByteArrayOutputStream()) {
            MatrixToImageWriter.writeToStream(matrix, "PNG", png);
            return png.toByteArray();
        }
    }
}
