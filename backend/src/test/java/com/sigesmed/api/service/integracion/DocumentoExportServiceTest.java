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
}
