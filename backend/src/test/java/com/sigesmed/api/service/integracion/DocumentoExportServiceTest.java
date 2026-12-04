package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.RecetaItem;
import com.sigesmed.api.domain.entity.ServicioComplementario;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class DocumentoExportServiceTest {

    private final DocumentoExportService service = new DocumentoExportService();

    @Test
    void generarTicketRecetaPdfYExcelProducenDocumentosValidos() throws Exception {
        Usuario u = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente p = new Paciente(u, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Especialidad esp = new Especialidad("Pediatría general");
        Doctor doc = new Doctor("Dra. Carmen Salazar", "CMP-0001", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 30));
        Cita citaMedica = new Cita(p, h, esp, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(citaMedica, "id", 10L);

        ServicioComplementario srv = new ServicioComplementario("Ecografías");
        Horario hs = new Horario(srv, LocalDate.of(2026, 12, 11), LocalTime.of(10, 0));
        Cita citaServicio = new Cita(p, hs, srv, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(citaServicio, "id", 11L);

        byte[] ticketPdf = service.generarTicketCitaPdf(citaMedica);
        assertTrue(ticketPdf.length > 500);
        assertTrue(new String(ticketPdf, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));

        Receta receta = new Receta(citaMedica, doc, p, "Faringitis aguda", "Hidratación constante", "EMITIDA");
        ReflectionTestUtils.setField(receta, "id", 21L);
        receta.addItem(new RecetaItem(null, "Paracetamol 500 mg", "198440", "1 tab", "c/8h", "3 días", null));
        byte[] recetaPdf = service.generarRecetaPdf(receta);
        assertTrue(recetaPdf.length > 500);
        assertTrue(new String(recetaPdf, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));

        byte[] excel = service.generarReporteCitasExcel(List.of(citaMedica, citaServicio));
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            Sheet sheet = wb.getSheet("Citas SIGESMED");
            assertNotNull(sheet);
            assertEquals(2, sheet.getLastRowNum());
            assertEquals("Pediatría general", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("Ecografías", sheet.getRow(2).getCell(5).getStringCellValue());
            assertEquals("Servicio", sheet.getRow(2).getCell(6).getStringCellValue());
        }
    }

    @Test
    void generarReporteYDocumentos_neutralizaInyeccionFormulasYHtmlPeligroso() throws Exception {
        assertEquals("'=CMD|'/C calc'!A0", DocumentoExportService.sanitizeExcelCell("=CMD|'/C calc'!A0"));
        assertEquals("'+1+1", DocumentoExportService.sanitizeExcelCell("+1+1"));
        assertEquals("'-2+3", DocumentoExportService.sanitizeExcelCell("-2+3"));
        assertEquals("'@SUM(A1)", DocumentoExportService.sanitizeExcelCell("@SUM(A1)"));
        assertEquals("' =1+1", DocumentoExportService.sanitizeExcelCell(" =1+1"));
        assertEquals("Texto normal", DocumentoExportService.sanitizeExcelCell("Texto normal"));
        assertEquals("", DocumentoExportService.sanitizeExcelCell(null));

        Usuario u = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente pMalicioso = new Paciente(u, "=CMD|'/C calc'!A0", "<script>alert(1)</script>", "' OR 1=1 --",
                "70000001", LocalDate.of(1995, 1, 1), "xss@test.pe");
        Especialidad esp = new Especialidad("+SUM(A1:B1)");
        Doctor doc = new Doctor("@INJECTION 😀", "CMP-0001", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 30));
        Cita cita = new Cita(pMalicioso, h, esp, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cita, "id", 99L);

        byte[] excel = service.generarReporteCitasExcel(List.of(cita));
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            Sheet sheet = wb.getSheet("Citas SIGESMED");
            assertTrue(sheet.getRow(1).getCell(3).getStringCellValue().startsWith("'="));
            assertTrue(sheet.getRow(1).getCell(5).getStringCellValue().startsWith("'+"));
            assertTrue(sheet.getRow(1).getCell(6).getStringCellValue().startsWith("'@"));
        }

        byte[] ticket = service.generarTicketCitaPdf(cita);
        assertTrue(ticket.length > 500);
        assertTrue(new String(ticket, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));

        Receta rec = new Receta(cita, doc, pMalicioso, "<script>alert(1)</script>", "' OR 1=1 -- 🩺", "EMITIDA");
        ReflectionTestUtils.setField(rec, "id", 100L);
        rec.addItem(new RecetaItem(null, "<b>Paracetamol</b> 😀", "161", "1", "c/8h", "3 días", "<img src=x>"));
        byte[] recetaPdf = service.generarRecetaPdf(rec);
        assertTrue(recetaPdf.length > 500);
        assertTrue(new String(recetaPdf, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));
    }

    @Test
    void generarDocumentos_camposOpcionalesVaciosYCitasSinEspecialidadNiDoctor() throws Exception {
        assertEquals("'\t=SUM(A1)", DocumentoExportService.sanitizeExcelCell("\t=SUM(A1)"));
        assertEquals("'\r-1", DocumentoExportService.sanitizeExcelCell("\r-1"));
        assertEquals("   ", DocumentoExportService.sanitizeExcelCell("   "));
        assertEquals(" Hola", DocumentoExportService.sanitizeExcelCell(" Hola"));

        Usuario u = new Usuario("70000002", "h", RolUsuario.PACIENTE);
        Paciente p = new Paciente(u, "Luis", "Quispe", null, "70000002", LocalDate.of(1992, 4, 2), "l@test.pe");
        Especialidad esp = new Especialidad("Medicina");
        Doctor doc = new Doctor("Dr. Perez", "CMP-10", Set.of(esp));
        Horario hServicio = new Horario(new ServicioComplementario("Rayos X"), LocalDate.of(2026, 12, 12), LocalTime.of(8, 0));
        Cita sinEspecialidad = new Cita(p, hServicio, (Especialidad) null, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(sinEspecialidad, "id", 101L);

        byte[] ticketSinDoc = service.generarTicketCitaPdf(sinEspecialidad);
        assertTrue(ticketSinDoc.length > 500);

        // Cita sin servicio ni especialidad -> fallback "Consulta" en ticket
        Horario hDoc = new Horario(doc, LocalDate.of(2026, 12, 12), LocalTime.of(9, 0));
        Cita sinServicioNiEsp = new Cita(p, hDoc, (Especialidad) null, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(sinServicioNiEsp, "id", 103L);
        assertTrue(service.generarTicketCitaPdf(sinServicioNiEsp).length > 500);

        Receta recConNulos = new Receta(sinEspecialidad, doc, p, null, null, "EMITIDA");
        ReflectionTestUtils.setField(recConNulos, "id", 104L);
        recConNulos.addItem(new RecetaItem(null, "Ibuprofeno", null, "400mg", "c/8h", "2d", "Con comida"));
        assertTrue(service.generarRecetaPdf(recConNulos).length > 500);

        Receta recSinOpcionales = new Receta(sinEspecialidad, doc, p, "", "   ", "EMITIDA");
        ReflectionTestUtils.setField(recSinOpcionales, "id", 102L);
        recSinOpcionales.addItem(new RecetaItem(null, "Ibuprofeno", null, "400mg", "c/8h", "2d", "Con comida"));
        byte[] recetaPdf = service.generarRecetaPdf(recSinOpcionales);
        assertTrue(recetaPdf.length > 500);

        byte[] excel = service.generarReporteCitasExcel(List.of(sinEspecialidad));
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            Sheet sheet = wb.getSheet("Citas SIGESMED");
            assertEquals("—", sheet.getRow(1).getCell(5).getStringCellValue());
            assertEquals("Servicio", sheet.getRow(1).getCell(6).getStringCellValue());
        }
    }
}
