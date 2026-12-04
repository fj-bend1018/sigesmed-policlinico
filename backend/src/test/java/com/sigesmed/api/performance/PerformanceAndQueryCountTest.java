package com.sigesmed.api.performance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PerformanceAndQueryCountTest {

    @Test
    void generarReporteCitasExcel_5000FilasRespondeBajo2SegundosYEsXlsxValido() {
        DocumentoExportService exportService = new DocumentoExportService();
        Especialidad esp = new Especialidad("Pediatría general");
        Doctor doc = new Doctor("Dra. Carmen Salazar", "CMP-001", Set.of(esp));
        Usuario u = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente p = new Paciente(u, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 30));
        OffsetDateTime now = OffsetDateTime.now();

        List<Cita> filas = new ArrayList<>(5000);
        for (int i = 1; i <= 5000; i++) {
            Cita c = new Cita(p, h, esp, i % 3 == 0 ? EstadoCita.ATENDIDA : EstadoCita.CONFIRMADA, now);
            ReflectionTestUtils.setField(c, "id", (long) i);
            filas.add(c);
        }

        // Warm-up corto para evitar varianza de inicialización POI en clase estática
        exportService.generarReporteCitasExcel(filas.subList(0, 10));

        long startNs = System.nanoTime();
        byte[] xlsx = exportService.generarReporteCitasExcel(filas);
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;

        assertTrue(xlsx.length > 50_000, "El XLSX de 5000 filas debe tener contenido sustancial");
        assertEquals('P', (char) xlsx[0]);
        assertEquals('K', (char) xlsx[1]);
        assertTrue(elapsedMs < 2000L, "Generar Excel de 5000 filas tardó " + elapsedMs + " ms (límite < 2000 ms)");
    }
}
