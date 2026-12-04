package com.sigesmed.api.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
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
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.RecetaItem;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.security.UsuarioPrincipal;
import com.sigesmed.api.service.integracion.AsistenteService;
import com.sigesmed.api.service.integracion.DniRateLimiter;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import com.sigesmed.api.service.integracion.FeriadosService;
import com.sigesmed.api.service.integracion.MercadoPagoService;
import com.sigesmed.api.service.integracion.ProveedorDni;
import com.sigesmed.api.service.integracion.RxNormService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(IntegracionesController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class, DocumentoExportService.class, DniRateLimiter.class })
class IntegracionesControllerTest {

    @Autowired private MockMvc mvc;
    @Autowired private DniRateLimiter dniRateLimiter;

    @BeforeEach
    void resetRateLimit() {
        dniRateLimiter.reset();
    }
    @MockitoBean private ProveedorDni proveedorDni;
    @MockitoBean private FeriadosService feriadosService;
    @MockitoBean private RxNormService rxNormService;
    @MockitoBean private AsistenteService asistenteService;
    @MockitoBean private MercadoPagoService mercadoPagoService;
    @MockitoBean private CitaRepository citaRepository;
    @MockitoBean private RecetaRepository recetaRepository;

    private UsuarioPrincipal principal(Long userId, String dni, RolUsuario rol) {
        Usuario u = new Usuario(dni, "hash", rol);
        ReflectionTestUtils.setField(u, "id", userId);
        return new UsuarioPrincipal(u);
    }

    private Cita buildCita(Long citaId, Long patientUserId, Long doctorUserId) {
        Usuario pu = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(pu, "id", patientUserId);
        Paciente p = new Paciente(pu, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Usuario du = new Usuario("62948173", "h", RolUsuario.DOCTOR);
        ReflectionTestUtils.setField(du, "id", doctorUserId);
        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen Salazar", "CMP-0001", Set.of(esp));
        doc.vincularUsuario(du, "carmen@sigesmed.pe");
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 30));
        Cita c = new Cita(p, h, esp, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", citaId);
        return c;
    }

    private Receta buildReceta(Long recetaId, Long patientUserId, Long doctorUserId) {
        Cita c = buildCita(20L, patientUserId, doctorUserId);
        Receta r = new Receta(c, c.getHorario().getDoctor(), c.getPaciente(), "Faringitis", "Tomar agua", "EMITIDA");
        ReflectionTestUtils.setField(r, "id", recetaId);
        r.addItem(new RecetaItem(null, "Amoxicilina 500 mg", "723", "1 cáp", "c/8h", "7 días", "Después de comer"));
        return r;
    }

    @Test
    void ticketPdf_titularRecepcionYAdminDescarganPdfValido_ajeno403_anonimo401() throws Exception {
        Cita c = buildCita(20L, 100L, 200L);
        when(citaRepository.findById(20L)).thenReturn(Optional.of(c));
        when(citaRepository.findById(999L)).thenReturn(Optional.empty());

        MvcResult ok = mvc.perform(get("/api/v1/citas/20/ticket.pdf").with(user(principal(100L, "70000001", RolUsuario.PACIENTE))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        byte[] pdfBytes = ok.getResponse().getContentAsByteArray();
        assertTrue(pdfBytes.length > 500);
        assertTrue(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));

        mvc.perform(get("/api/v1/citas/20/ticket.pdf").with(user(principal(101L, "70000002", RolUsuario.PACIENTE))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/citas/20/ticket.pdf").with(user(principal(300L, "48291637", RolUsuario.RECEPCIONISTA))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/citas/20/ticket.pdf").with(user(principal(400L, "40000001", RolUsuario.ADMINISTRADOR))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/citas/20/ticket.pdf").with(user(principal(200L, "62948173", RolUsuario.DOCTOR))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/citas/999/ticket.pdf").with(user(principal(100L, "70000001", RolUsuario.PACIENTE))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/citas/20/ticket.pdf")).andExpect(status().isUnauthorized());
    }

    @Test
    void recetaPdf_titularYDoctorAutorDescarganPdf_ajenos403() throws Exception {
        Receta r = buildReceta(30L, 100L, 200L);
        when(recetaRepository.findById(30L)).thenReturn(Optional.of(r));
        when(recetaRepository.findById(999L)).thenReturn(Optional.empty());

        MvcResult ok = mvc.perform(get("/api/v1/recetas/30/pdf").with(user(principal(100L, "70000001", RolUsuario.PACIENTE))))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andReturn();
        byte[] pdfBytes = ok.getResponse().getContentAsByteArray();
        assertTrue(pdfBytes.length > 500);
        assertTrue(new String(pdfBytes, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));

        mvc.perform(get("/api/v1/recetas/30/pdf").with(user(principal(200L, "62948173", RolUsuario.DOCTOR))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/recetas/30/pdf").with(user(principal(400L, "40000001", RolUsuario.ADMINISTRADOR))))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/recetas/30/pdf").with(user(principal(101L, "70000002", RolUsuario.PACIENTE))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/recetas/30/pdf").with(user(principal(201L, "62948199", RolUsuario.DOCTOR))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/recetas/30/pdf").with(user(principal(300L, "48291637", RolUsuario.RECEPCIONISTA))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/recetas/999/pdf").with(user(principal(100L, "70000001", RolUsuario.PACIENTE))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/recetas/30/pdf")).andExpect(status().isUnauthorized());
    }

    @Test
    void mercadoPagoPreferencia_verificarYWebhook() throws Exception {
        when(mercadoPagoService.crearPreferenciaParaUsuario(20L, new BigDecimal("40.00"), 100L))
                .thenReturn(new MercadoPagoService.PreferenciaResult(true, "PREF-1", "https://mp/init", "https://mp/sbx", "Preferencia creada."));
        when(mercadoPagoService.verificarYRegistrarPagoParaUsuario("PAY-1", 300L, "RECEPCIONISTA"))
                .thenReturn(new MercadoPagoService.VerificacionResult("APROBADO", "PAY-1", 20L, "Estado proveedor: approved"));
        when(mercadoPagoService.verificarYRegistrarPagoParaUsuario("PAY-AJENO", 101L, "PACIENTE"))
                .thenThrow(new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN, "No puedes verificar pagos de otra cuenta."));
        when(mercadoPagoService.verificarYRegistrarPago("PAY-1"))
                .thenReturn(new MercadoPagoService.VerificacionResult("APROBADO", "PAY-1", 20L, "Estado proveedor: approved"));
        when(mercadoPagoService.validarFirmaWebhook("ts=1,v1=valid", "req-1", "PAY-1")).thenReturn(true);
        when(mercadoPagoService.validarFirmaWebhook("ts=1,v1=bad", "req-1", "PAY-2")).thenReturn(false);

        mvc.perform(post("/api/v1/pagos/mercadopago/preferencia")
                        .with(user(principal(100L, "70000001", RolUsuario.PACIENTE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"monto\":40.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferenceId").value("PREF-1"));

        mvc.perform(post("/api/v1/pagos/mercadopago/preferencia")
                        .with(user(principal(200L, "62948173", RolUsuario.DOCTOR)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"monto\":40.00}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/pagos/mercadopago/verificar")
                        .param("paymentId", "PAY-1")
                        .with(user(principal(300L, "48291637", RolUsuario.RECEPCIONISTA))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("APROBADO"));

        mvc.perform(get("/api/v1/pagos/mercadopago/verificar")
                        .param("paymentId", "PAY-AJENO")
                        .with(user(principal(101L, "70000002", RolUsuario.PACIENTE))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/pagos/mercadopago/webhook")
                        .header("x-signature", "ts=1,v1=valid")
                        .header("x-request-id", "req-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"data\":{\"id\":\"PAY-1\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));

        mvc.perform(post("/api/v1/pagos/mercadopago/webhook")
                        .header("x-signature", "ts=1,v1=bad")
                        .header("x-request-id", "req-1")
                        .param("data.id", "PAY-2"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.ok").value(false));

        verify(mercadoPagoService, never()).verificarYRegistrarPago("PAY-2");
    }

    @Test
    void estadoIntegraciones_soloAdminYNoExponeClavesSecretas() throws Exception {
        when(proveedorDni.isConfigurado()).thenReturn(true);
        when(mercadoPagoService.isConfigurado()).thenReturn(true);
        when(asistenteService.isConfigurado()).thenReturn(true);

        mvc.perform(get("/api/v1/administrador/integraciones/estado")
                        .with(user(principal(400L, "40000001", RolUsuario.ADMINISTRADOR))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].nombre").value("RENIEC"))
                .andExpect(content().string(not(containsString("APP_USR"))))
                .andExpect(content().string(not(containsString("AIza"))))
                .andExpect(content().string(not(containsString("token="))));

        mvc.perform(get("/api/v1/administrador/integraciones/estado")
                        .with(user(principal(100L, "70000001", RolUsuario.PACIENTE))))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/integraciones/estado"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void dniFeriadosRxNormYAsistenteEndpoints() throws Exception {
        when(proveedorDni.consultar("72050729"))
                .thenReturn(new ProveedorDni.DniLookupResult("72050729", "Fabrizio", "Durand", "Bendezu", "Fabrizio Durand Bendezu", "apisperu", true, "Consulta exitosa.", "MASCULINO"));
        when(feriadosService.obtenerFeriados(2026))
                .thenReturn(List.of(new FeriadosService.FeriadoPeru("2026-07-28", "Día de la Independencia", "Independence Day", true)));
        when(rxNormService.buscar("Paracetamol"))
                .thenReturn(List.of(new RxNormService.RxNormMatch("198440", "Acetaminophen 500 MG Oral Tablet", "SCD")));
        when(asistenteService.consultar("horario"))
                .thenReturn(new AsistenteService.AsistenteResponse("Lun-Sáb 8:00 a 20:00", "FAQ SIGESMED", false));

        mvc.perform(get("/api/v1/integraciones/dni/72050729"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombres").value("Fabrizio"))
                .andExpect(jsonPath("$.apellidoPaterno").value("Durand"))
                .andExpect(jsonPath("$.apellidoMaterno").value("Bendezu"))
                .andExpect(jsonPath("$.dni").doesNotExist())
                .andExpect(jsonPath("$.genero").doesNotExist())
                .andExpect(jsonPath("$.fuente").doesNotExist())
                .andExpect(jsonPath("$.mensaje").doesNotExist());

        mvc.perform(get("/api/v1/feriados/2026"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fecha").value("2026-07-28"));

        mvc.perform(get("/api/v1/medicamentos/rxnorm").param("q", "Paracetamol")
                        .with(user(principal(200L, "62948173", RolUsuario.DOCTOR))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].rxcui").value("198440"));

        mvc.perform(get("/api/v1/medicamentos/rxnorm").param("q", "Paracetamol")
                        .with(user(principal(100L, "70000001", RolUsuario.PACIENTE))))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/asistente/consultar")
                        .with(user(principal(100L, "70000001", RolUsuario.PACIENTE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"horario\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fuente").value("FAQ SIGESMED"));

        mvc.perform(post("/api/v1/asistente/consultar")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pregunta\":\"horario\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void consultarDni_limite10PorMinutoPorIpY429EnLa11() throws Exception {
        when(proveedorDni.consultar("72050729"))
                .thenReturn(new ProveedorDni.DniLookupResult("72050729", "Fabrizio", "Durand", "Bendezu",
                        "Fabrizio Durand Bendezu", "apisperu", true, "Consulta exitosa.", "MASCULINO"));

        for (int i = 1; i <= 10; i++) {
            mvc.perform(get("/api/v1/integraciones/dni/72050729").header("X-Forwarded-For", "198.51.100.42"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.nombres").value("Fabrizio"));
        }

        mvc.perform(get("/api/v1/integraciones/dni/72050729").header("X-Forwarded-For", "198.51.100.42"))
                .andExpect(status().isTooManyRequests());

        // Otra IP distinta conserva su cuota independiente
        mvc.perform(get("/api/v1/integraciones/dni/72050729").header("X-Forwarded-For", "198.51.100.99"))
                .andExpect(status().isOk());
    }
}
