package com.sigesmed.api.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Medicamento;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.ServicioComplementario;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.MedicamentoRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(FarmaciaAdminController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class, DocumentoExportService.class })
class FarmaciaAdminControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private MedicamentoRepository medRepo;
    @MockitoBean private RecetaRepository recetaRepo;
    @MockitoBean private CitaRepository citaRepo;

    private List<Cita> sampleCitas() {
        Usuario pu = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente p1 = new Paciente(pu, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen Salazar", "CMP-0001", Set.of(esp));
        ServicioComplementario srv = new ServicioComplementario("Laboratorio clínico");

        Horario h1 = new Horario(doc, LocalDate.of(2026, 12, 1), LocalTime.of(9, 0));
        Cita c1 = new Cita(p1, h1, esp, EstadoCita.ATENDIDA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c1, "id", 1L);

        Horario h2 = new Horario(doc, LocalDate.of(2026, 12, 2), LocalTime.of(10, 0));
        Cita c2 = new Cita(p1, h2, esp, EstadoCita.NO_ASISTIO, OffsetDateTime.now());
        ReflectionTestUtils.setField(c2, "id", 2L);

        Horario h3 = new Horario(srv, LocalDate.of(2026, 12, 3), LocalTime.of(11, 0));
        Cita c3 = new Cita(p1, h3, srv, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c3, "id", 3L);

        Horario h4 = new Horario(doc, LocalDate.of(2026, 11, 20), LocalTime.of(8, 0));
        Cita c4 = new Cita(p1, h4, esp, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c4, "id", 4L);

        return List.of(c1, c2, c3, c4);
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void medicamentos_listarYCrearEstadosSegunStock() throws Exception {
        Medicamento m1 = new Medicamento("MED-001", "723", "Amoxicilina 500 mg", "Cápsula", 50, new BigDecimal("1.20"), null);
        when(medRepo.findAllByOrderByNombreAsc()).thenReturn(List.of(m1));
        when(medRepo.findByCodigoIgnoreCase(any())).thenReturn(Optional.empty());
        when(medRepo.save(any(Medicamento.class))).thenAnswer(inv -> {
            Medicamento saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 10L);
            return saved;
        });

        mvc.perform(get("/api/v1/administrador/medicamentos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].estado").value("DISPONIBLE"));

        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"MED-010\",\"rxcui\":\"198440\",\"nombre\":\"Paracetamol 500 mg\",\"presentacion\":\"Tableta\",\"stock\":50,\"precio\":0.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("DISPONIBLE"));

        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"MED-011\",\"nombre\":\"Ibuprofeno 200 mg\",\"presentacion\":\"Jarabe\",\"stock\":10,\"precio\":8.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("STOCK_BAJO"));

        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"MED-012\",\"nombre\":\"Loratadina 10 mg\",\"presentacion\":\"Tableta\",\"stock\":0,\"precio\":0.60}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("AGOTADO"));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void crearMedicamento_camposVacios400YCodigoDuplicado409() throws Exception {
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"\",\"nombre\":\"Paracetamol\",\"stock\":10}"))
                .andExpect(status().isBadRequest());

        Medicamento existente = new Medicamento("MED-001", "723", "Amoxicilina", "Cápsula", 20, BigDecimal.ONE, null);
        when(medRepo.findByCodigoIgnoreCase("MED-001")).thenReturn(Optional.of(existente));

        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"MED-001\",\"nombre\":\"Duplicado\",\"stock\":10}"))
                .andExpect(status().isConflict());

        verify(medRepo, never()).save(any());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void actualizarMedicamento_actualizaStockYEstadoYDevuelve404SiNoExiste() throws Exception {
        Medicamento med = new Medicamento("MED-001", "723", "Amoxicilina", "Cápsula", 0, BigDecimal.ONE, null);
        ReflectionTestUtils.setField(med, "id", 1L);
        when(medRepo.findById(1L)).thenReturn(Optional.of(med));
        when(medRepo.findById(999L)).thenReturn(Optional.empty());
        when(medRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(put("/api/v1/administrador/medicamentos/1").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stock\":25,\"precio\":1.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(25))
                .andExpect(jsonPath("$.estado").value("DISPONIBLE"));

        mvc.perform(put("/api/v1/administrador/medicamentos/999").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stock\":5}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void recetasRecientes_devuelveListado() throws Exception {
        Usuario pu = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente p = new Paciente(pu, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen", "CMP-01", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 1), LocalTime.of(9, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.ATENDIDA, OffsetDateTime.now());
        Receta r = new Receta(c, doc, p, "Control", "Reposo", "EMITIDA");
        ReflectionTestUtils.setField(r, "id", 31L);
        when(recetaRepo.findTop20ByOrderByCreadoEnDesc()).thenReturn(List.of(r));

        mvc.perform(get("/api/v1/administrador/recetas-recientes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(31))
                .andExpect(jsonPath("$[0].paciente").value("Ana Torres"))
                .andExpect(jsonPath("$[0].doctor").value("Dra. Carmen"))
                .andExpect(jsonPath("$[0].estado").value("EMITIDA"));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void reportesResumen_conteosExactosYFiltroFechas() throws Exception {
        List<Cita> todas = sampleCitas();
        when(citaRepo.findForReportBetween(LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31)))
                .thenReturn(todas);
        when(citaRepo.findForReportBetween(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3)))
                .thenReturn(todas.subList(0, 3));

        mvc.perform(get("/api/v1/administrador/reportes/resumen"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.atendidas").value(1))
                .andExpect(jsonPath("$.ausencias").value(1))
                .andExpect(jsonPath("$.servicios").value(1));

        mvc.perform(get("/api/v1/administrador/reportes/resumen")
                        .param("desde", "2026-12-01")
                        .param("hasta", "2026-12-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.atendidas").value(1))
                .andExpect(jsonPath("$.ausencias").value(1))
                .andExpect(jsonPath("$.servicios").value(1));

        mvc.perform(get("/api/v1/administrador/reportes/resumen")
                        .param("desde", "2026-12-10")
                        .param("hasta", "2026-12-01"))
                .andExpect(status().isBadRequest());

        verify(citaRepo).findForReportBetween(LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31));
        verify(citaRepo).findForReportBetween(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3));
        verify(citaRepo, never()).findAll();
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void exportarExcel_generaXlsxValidoConFilasEsperadas() throws Exception {
        List<Cita> filtradas = sampleCitas().subList(0, 3);
        when(citaRepo.findForReportBetween(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3)))
                .thenReturn(filtradas);

        MvcResult result = mvc.perform(get("/api/v1/administrador/reportes/citas.xlsx")
                        .param("desde", "2026-12-01")
                        .param("hasta", "2026-12-03"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"reporte-citas-sigesmed.xlsx\""))
                .andReturn();

        byte[] bytes = result.getResponse().getContentAsByteArray();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet("Citas SIGESMED");
            assertNotNull(sheet);
            assertEquals("ID", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("Estado", sheet.getRow(0).getCell(7).getStringCellValue());
            assertEquals(3, sheet.getLastRowNum()); // 1 header + 3 filtered rows (cita 4 de noviembre fuera de rango)
            assertEquals("ATENDIDA", sheet.getRow(1).getCell(7).getStringCellValue());
            assertEquals("Laboratorio clínico", sheet.getRow(3).getCell(5).getStringCellValue());
        }

        verify(citaRepo).findForReportBetween(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3));
        verify(citaRepo, never()).findAll();

        mvc.perform(get("/api/v1/administrador/reportes/citas.xlsx")
                        .param("desde", "2026-12-10")
                        .param("hasta", "2026-12-01"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void endpointsAdmin_sinSesionDevuelve401() throws Exception {
        mvc.perform(get("/api/v1/administrador/medicamentos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/administrador/reportes/resumen")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/administrador/reportes/citas.xlsx")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "DOCTOR")
    void endpointsAdmin_doctorDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/administrador/medicamentos")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/reportes/resumen")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/reportes/citas.xlsx")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "PACIENTE")
    void endpointsAdmin_pacienteDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/administrador/medicamentos")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/reportes/resumen")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void medicamentos_validacionesRangoActualizacionParcialYReportesSoloUnaFecha() throws Exception {
        when(medRepo.findByCodigoIgnoreCase(any())).thenReturn(Optional.empty());
        when(medRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Presentación nula defaults a "Unidad" y precio negativo / stock > 1M -> 400
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"MED-020\",\"rxcui\":\" 123 \",\"nombre\":\"Ibu\",\"presentacion\":\"\",\"stock\":20,\"precio\":2.5,\"imagenUrl\":\" https://img.test/a.png \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.presentacion").value("Unidad"));

        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"" + "C".repeat(41) + "\",\"nombre\":\"X\",\"stock\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"rxcui\":\"" + "R".repeat(41) + "\",\"nombre\":\"X\",\"stock\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"" + "N".repeat(181) + "\",\"stock\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"X\",\"presentacion\":\"" + "P".repeat(121) + "\",\"stock\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"X\",\"imagenUrl\":\"" + "U".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"X\",\"stock\":-1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"X\",\"precio\":-0.10}"))
                .andExpect(status().isBadRequest());

        // Actualizar con id inválido (0 -> 400) y campos completos
        mvc.perform(put("/api/v1/administrador/medicamentos/0").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"N\"}"))
                .andExpect(status().isBadRequest());

        Medicamento existente = new Medicamento("MED-020", null, "Ibu", "Unidad", 20, BigDecimal.ONE, null);
        ReflectionTestUtils.setField(existente, "id", 20L);
        when(medRepo.findById(20L)).thenReturn(Optional.of(existente));
        mvc.perform(put("/api/v1/administrador/medicamentos/20").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ibuprofeno\",\"presentacion\":\"Tableta\",\"rxcui\":\"5640\",\"imagenUrl\":\"https://img.test/b.png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombre").value("Ibuprofeno"));

        // Reporte solo con "desde" o solo con "hasta"
        when(citaRepo.findForReportBetween(any(), any())).thenReturn(sampleCitas());
        mvc.perform(get("/api/v1/administrador/reportes/resumen").param("desde", "2026-11-01"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/administrador/reportes/resumen").param("hasta", "2026-12-31"))
                .andExpect(status().isOk());

        // Límites superiores de stock (> 1_000_000) y precio (> 999999.99), código/nombre nulos e id null en PUT
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"X\",\"stock\":1000001}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"nombre\":\"X\",\"precio\":1000000.00}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codigo\":\"C1\",\"stock\":1}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/administrador/medicamentos/20").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"  \",\"presentacion\":\"  \"}"))
                .andExpect(status().isOk());

        FarmaciaAdminController direct = new FarmaciaAdminController(medRepo, recetaRepo, citaRepo, new DocumentoExportService());
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.crearMedicamento(null));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.actualizarMedicamento(null, new FarmaciaAdminController.MedPayload(null, null, null, null, null, null, null)));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.actualizarMedicamento(20L, null));
    }
}
