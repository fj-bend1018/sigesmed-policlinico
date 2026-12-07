package com.sigesmed.api.security;

import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.controller.AdminPagosController;
import com.sigesmed.api.controller.AdministracionController;
import com.sigesmed.api.controller.AuthController;
import com.sigesmed.api.controller.CitaController;
import com.sigesmed.api.controller.CuentaController;
import com.sigesmed.api.controller.DisponibilidadController;
import com.sigesmed.api.controller.DoctorClinicoController;
import com.sigesmed.api.controller.DoctorPortalController;
import com.sigesmed.api.controller.FarmaciaAdminController;
import com.sigesmed.api.controller.HealthController;
import com.sigesmed.api.controller.IntegracionesController;
import com.sigesmed.api.controller.PacienteModulosController;
import com.sigesmed.api.controller.RecepcionPagosController;
import com.sigesmed.api.controller.RecepcionistaController;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.FamiliarPaciente;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.RecetaItem;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.dto.cuenta.PerfilResponse;
import com.sigesmed.api.exception.ApiException;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.ConsultaClinicaRepository;
import com.sigesmed.api.repository.DoctorRepository;
import com.sigesmed.api.repository.FamiliarPacienteRepository;
import com.sigesmed.api.repository.HorarioRepository;
import com.sigesmed.api.repository.MedicamentoRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.repository.RecepcionistaRepository;
import com.sigesmed.api.service.AdministracionService;
import com.sigesmed.api.service.CitaManagementService;
import com.sigesmed.api.service.CitaService;
import com.sigesmed.api.service.CuentaService;
import com.sigesmed.api.service.DisponibilidadService;
import com.sigesmed.api.service.PagoWalletCajaService;
import com.sigesmed.api.service.auth.AuthService;
import com.sigesmed.api.service.integracion.AsistenteService;
import com.sigesmed.api.service.integracion.DniRateLimiter;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import com.sigesmed.api.service.integracion.FeriadosService;
import com.sigesmed.api.service.integracion.MercadoPagoService;
import com.sigesmed.api.service.integracion.ProveedorDni;
import com.sigesmed.api.service.integracion.RxNormService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest({
        AdministracionController.class,
        AdminPagosController.class,
        AuthController.class,
        CitaController.class,
        CuentaController.class,
        DisponibilidadController.class,
        DoctorClinicoController.class,
        DoctorPortalController.class,
        FarmaciaAdminController.class,
        HealthController.class,
        IntegracionesController.class,
        PacienteModulosController.class,
        RecepcionistaController.class,
        RecepcionPagosController.class
})
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class, DniRateLimiter.class })
class AuthorizationMatrixTest {

    @Autowired private MockMvc mvc;
    @Autowired private DniRateLimiter dniRateLimiter;

    @MockitoBean private AdministracionService adminService;
    @MockitoBean private AuthService authService;
    @MockitoBean private SecurityContextRepository securityContextRepository;
    @MockitoBean private CitaService citaService;
    @MockitoBean private CitaManagementService managementService;
    @MockitoBean private CuentaService cuentaService;
    @MockitoBean private DisponibilidadService disponibilidadService;
    @MockitoBean private ConsultaClinicaRepository consultaRepo;
    @MockitoBean private RecetaRepository recetaRepo;
    @MockitoBean private MedicamentoRepository medRepo;
    @MockitoBean private CitaRepository citaRepo;
    @MockitoBean private DoctorRepository doctorRepo;
    @MockitoBean private HorarioRepository horarioRepo;
    @MockitoBean private PacienteRepository pacienteRepo;
    @MockitoBean private RecepcionistaRepository recepcionistaRepo;
    @MockitoBean private FamiliarPacienteRepository famRepo;
    @MockitoBean private PagoTransaccionRepository txRepo;
    @MockitoBean private PagoWalletCajaService walletCajaService;
    @MockitoBean private ProveedorDni proveedorDni;
    @MockitoBean private FeriadosService feriadosService;
    @MockitoBean private RxNormService rxNormService;
    @MockitoBean private AsistenteService asistenteService;
    @MockitoBean private MercadoPagoService mercadoPagoService;
    @MockitoBean private DocumentoExportService exportService;

    private UsuarioPrincipal principal(Long id, RolUsuario rol, String dni) {
        Usuario u = new Usuario(dni, "hash", rol);
        ReflectionTestUtils.setField(u, "id", id);
        return new UsuarioPrincipal(u);
    }

    @BeforeEach
    void setUp() {
        dniRateLimiter.reset();

        Usuario puA = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(puA, "id", 10L);
        Paciente pacA = new Paciente(puA, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        ReflectionTestUtils.setField(pacA, "id", 100L);

        Usuario puB = new Usuario("70000002", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(puB, "id", 11L);
        Paciente pacB = new Paciente(puB, "Luis", "Soto", "Paz", "70000002", LocalDate.of(1994, 2, 2), "luis@test.pe");
        ReflectionTestUtils.setField(pacB, "id", 101L);

        Especialidad esp = new Especialidad("Pediatría");
        ReflectionTestUtils.setField(esp, "id", 1L);

        Usuario duA = new Usuario("62948173", "h", RolUsuario.DOCTOR);
        ReflectionTestUtils.setField(duA, "id", 20L);
        Doctor docA = new Doctor("Dra. Carmen", "CMP-001", Set.of(esp));
        ReflectionTestUtils.setField(docA, "id", 200L);
        docA.vincularUsuario(duA, "carmen@test.pe");

        Usuario duB = new Usuario("62948174", "h", RolUsuario.DOCTOR);
        ReflectionTestUtils.setField(duB, "id", 21L);
        Doctor docB = new Doctor("Dr. Jorge", "CMP-002", Set.of(esp));
        ReflectionTestUtils.setField(docB, "id", 201L);
        docB.vincularUsuario(duB, "jorge@test.pe");

        Horario horA = new Horario(docA, LocalDate.of(2026, 12, 15), LocalTime.of(9, 0));
        Cita citaA = new Cita(pacA, horA, esp, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(citaA, "id", 500L);

        Receta recA = new Receta(citaA, docA, pacA, "Control", "Agua", "EMITIDA");
        ReflectionTestUtils.setField(recA, "id", 600L);
        recA.addItem(new RecetaItem(null, "Paracetamol", "161", "1", "c/8h", "3d", ""));

        FamiliarPaciente famA = new FamiliarPaciente(pacA, "71112222", "Mateo", "Torres", "Hijo", null);
        ReflectionTestUtils.setField(famA, "id", 700L);

        PagoTransaccion tx = new PagoTransaccion(citaA, "MERCADOPAGO_TARJETA", "MP-1", "APROBADO", new BigDecimal("40.00"), "ok");
        ReflectionTestUtils.setField(tx, "id", 800L);

        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(pacA));
        when(pacienteRepo.findByUsuario_Id(11L)).thenReturn(Optional.of(pacB));
        when(doctorRepo.findByUsuario_Id(20L)).thenReturn(Optional.of(docA));
        when(doctorRepo.findByUsuario_Id(21L)).thenReturn(Optional.of(docB));
        when(citaRepo.findById(500L)).thenReturn(Optional.of(citaA));
        when(recetaRepo.findById(600L)).thenReturn(Optional.of(recA));
        when(famRepo.findById(700L)).thenReturn(Optional.of(famA));
        when(txRepo.findById(800L)).thenReturn(Optional.of(tx));
        when(txRepo.findById(9999L)).thenReturn(Optional.empty());

        when(cuentaService.obtener(anyLong())).thenReturn(new PerfilResponse(RolUsuario.PACIENTE, "70000001", "Ana", "Torres", "Vega", "ana@test.pe", "999888777", "Lima"));
        when(exportService.generarTicketCitaPdf(any())).thenReturn("%PDF-1.4 mock".getBytes());
        when(exportService.generarRecetaPdf(any())).thenReturn("%PDF-1.4 mock".getBytes());
        when(exportService.generarReporteCitasExcel(any())).thenReturn("PK".getBytes());
        when(proveedorDni.consultar(anyString())).thenReturn(new ProveedorDni.DniLookupResult("72050729", "Fabrizio", "Durand", "Bendezu", "Fabrizio Durand Bendezu", "apisperu", true, "ok", "MASCULINO"));
        when(asistenteService.consultar(anyString())).thenReturn(new AsistenteService.AsistenteResponse("ok", "FAQ", false));
        when(asistenteService.consultarPublico(anyString())).thenReturn(new AsistenteService.AsistenteResponse("ok", "FAQ", false));
        when(mercadoPagoService.verificarYRegistrarPagoParaUsuario("PAY-AJENO", 11L, "PACIENTE"))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));
        when(mercadoPagoService.verificarYRegistrarPagoParaUsuario("PAY-1", 10L, "PACIENTE"))
                .thenReturn(new MercadoPagoService.VerificacionResult("APROBADO", "PAY-1", 500L, "ok"));
        when(mercadoPagoService.verificarYRegistrarPagoParaUsuario("PAY-1", 30L, "RECEPCIONISTA"))
                .thenReturn(new MercadoPagoService.VerificacionResult("APROBADO", "PAY-1", 500L, "ok"));
        when(mercadoPagoService.verificarYRegistrarPagoParaUsuario("PAY-1", 40L, "ADMINISTRADOR"))
                .thenReturn(new MercadoPagoService.VerificacionResult("APROBADO", "PAY-1", 500L, "ok"));
        when(mercadoPagoService.validarFirmaWebhook(any(), any(), any())).thenReturn(false);

        when(citaService.obtenerPropia(11L, 500L)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Cita no encontrada"));
        when(managementService.cancelarPropia(11L, 500L, null)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Cita no encontrada"));
        when(managementService.reprogramarPropia(11L, 500L, 1L)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "Cita no encontrada"));
    }

    static Stream<Arguments> endpointRoleMatrix() {
        // route, method, body, anon, pac, recep, admin, doc
        return Stream.of(
                Arguments.of("/api/v1/health", HttpMethod.GET, null, 200, 200, 200, 200, 200),
                Arguments.of("/api/v1/csrf", HttpMethod.GET, null, 204, 204, 204, 204, 204),
                Arguments.of("/api/v1/especialidades", HttpMethod.GET, null, 200, 200, 200, 200, 200),
                Arguments.of("/api/v1/servicios-complementarios", HttpMethod.GET, null, 200, 200, 200, 200, 200),
                Arguments.of("/api/v1/feriados/2026", HttpMethod.GET, null, 200, 200, 200, 200, 200),
                Arguments.of("/api/v1/integraciones/dni/72050729", HttpMethod.GET, null, 200, 200, 200, 200, 200),
                Arguments.of("/api/v1/publico/asistente?pregunta=horarios", HttpMethod.GET, null, 200, 200, 200, 200, 200),

                Arguments.of("/api/v1/cuenta/me", HttpMethod.GET, null, 401, 200, 200, 200, 200),
                Arguments.of("/api/v1/asistente/consultar", HttpMethod.POST, "{\"pregunta\":\"hola\"}", 401, 200, 200, 200, 200),

                Arguments.of("/api/v1/citas/mias", HttpMethod.GET, null, 401, 200, 403, 403, 403),
                Arguments.of("/api/v1/pacientes/familiares", HttpMethod.GET, null, 401, 200, 403, 403, 403),
                Arguments.of("/api/v1/pacientes/recetas", HttpMethod.GET, null, 401, 200, 403, 403, 403),
                Arguments.of("/api/v1/pagos/mercadopago/configuracion?citaId=500", HttpMethod.GET, null, 401, 200, 403, 403, 403),
                Arguments.of("/api/v1/pagos/mercadopago/verificar?paymentId=PAY-1", HttpMethod.GET, null, 401, 200, 200, 200, 403),
                Arguments.of("/api/v1/citas/500/ticket.pdf", HttpMethod.GET, null, 401, 200, 200, 200, 403),
                Arguments.of("/api/v1/recetas/600/pdf", HttpMethod.GET, null, 401, 200, 403, 200, 200),

                Arguments.of("/api/v1/doctor/resumen", HttpMethod.GET, null, 401, 403, 403, 403, 200),
                Arguments.of("/api/v1/doctor/citas", HttpMethod.GET, null, 401, 403, 403, 403, 200),
                Arguments.of("/api/v1/doctor/horarios", HttpMethod.GET, null, 401, 403, 403, 403, 200),
                Arguments.of("/api/v1/doctor/consultas/500", HttpMethod.GET, null, 401, 403, 403, 403, 200),
                Arguments.of("/api/v1/doctor/medicamentos-stock", HttpMethod.GET, null, 401, 403, 403, 403, 200),
                Arguments.of("/api/v1/medicamentos/rxnorm?q=paracetamol", HttpMethod.GET, null, 401, 403, 403, 200, 200),

                Arguments.of("/api/v1/recepcionista/citas", HttpMethod.GET, null, 401, 403, 200, 403, 403),
                Arguments.of("/api/v1/recepcionista/transacciones", HttpMethod.GET, null, 401, 403, 200, 403, 403),
                Arguments.of("/api/v1/recepcionista/transacciones/800", HttpMethod.GET, null, 401, 403, 200, 403, 403),

                Arguments.of("/api/v1/administrador/doctores", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/horarios", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/recepcionistas", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/medicamentos", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/recetas-recientes", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/reportes/resumen", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/reportes/citas.xlsx", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/transacciones", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/transacciones/800", HttpMethod.GET, null, 401, 403, 403, 200, 403),
                Arguments.of("/api/v1/administrador/integraciones/estado", HttpMethod.GET, null, 401, 403, 403, 200, 403)
        );
    }

    @ParameterizedTest(name = "{1} {0} -> [anon={3}, pac={4}, rec={5}, adm={6}, doc={7}]")
    @MethodSource("endpointRoleMatrix")
    void matrizCompleta5Identidades(String url, HttpMethod method, String body,
            int expAnon, int expPac, int expRec, int expAdm, int expDoc) throws Exception {
        dniRateLimiter.reset();
        performAs(null, url, method, body).andExpect(status().is(expAnon));
        performAs(principal(10L, RolUsuario.PACIENTE, "70000001"), url, method, body).andExpect(status().is(expPac));
        performAs(principal(30L, RolUsuario.RECEPCIONISTA, "48291637"), url, method, body).andExpect(status().is(expRec));
        performAs(principal(40L, RolUsuario.ADMINISTRADOR, "74829105"), url, method, body).andExpect(status().is(expAdm));
        performAs(principal(20L, RolUsuario.DOCTOR, "62948173"), url, method, body).andExpect(status().is(expDoc));
    }

    private org.springframework.test.web.servlet.ResultActions performAs(UsuarioPrincipal principal, String url,
            HttpMethod method, String body) throws Exception {
        MockHttpServletRequestBuilder req = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(method, url);
        if (principal != null) req = req.with(user(principal));
        if (method != HttpMethod.GET) req = req.with(csrf());
        if (body != null) req = req.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(req);
    }

    @Test
    void mismoRolUsuarioAjenoEnRutasConIdNuncaDevuelve200() throws Exception {
        UsuarioPrincipal pacB = principal(11L, RolUsuario.PACIENTE, "70000002");
        UsuarioPrincipal docB = principal(21L, RolUsuario.DOCTOR, "62948174");
        UsuarioPrincipal recep = principal(30L, RolUsuario.RECEPCIONISTA, "48291637");
        UsuarioPrincipal admin = principal(40L, RolUsuario.ADMINISTRADOR, "74829105");

        mvc.perform(get("/api/v1/citas/500").with(user(pacB)))
                .andExpect(status().is(anyOf(is(403), is(404))));
        mvc.perform(post("/api/v1/citas/500/cancelacion").with(user(pacB)).with(csrf()))
                .andExpect(status().is(anyOf(is(403), is(404))));
        mvc.perform(put("/api/v1/citas/500/horario").with(user(pacB)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"horarioId\":1}"))
                .andExpect(status().is(anyOf(is(403), is(404))));
        mvc.perform(get("/api/v1/pagos/mercadopago/verificar").param("paymentId", "PAY-AJENO").with(user(pacB)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/citas/500/ticket.pdf").with(user(pacB)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/recetas/600/pdf").with(user(pacB)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/pacientes/familiares/700").with(user(pacB)).with(csrf()))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/recetas/600/pdf").with(user(docB)))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/doctor/consultas/500").with(user(docB)))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/doctor/consultas/500").with(user(docB)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motivoConsulta\":\"x\",\"notasClinicas\":\"x\",\"diagnostico\":\"x\",\"finalizar\":false}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/doctor/recetas").with(user(docB)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"citaId\":500,\"diagnostico\":\"x\",\"estado\":\"EMITIDA\",\"items\":[{\"nombreMedicamento\":\"Paracetamol\",\"dosis\":\"1\",\"frecuencia\":\"c/8h\",\"duracion\":\"3d\"}]}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/doctor/citas/500/estado").with(user(docB)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"estado\":\"ATENDIDA\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/recepcionista/transacciones/9999").with(user(recep))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/administrador/transacciones/9999").with(user(admin))).andExpect(status().isNotFound());
    }

    @Test
    void escriturasSinTokenCsrfDevuelven403YWebhookNoExigeCsrf() throws Exception {
        UsuarioPrincipal pac = principal(10L, RolUsuario.PACIENTE, "70000001");
        UsuarioPrincipal doc = principal(20L, RolUsuario.DOCTOR, "62948173");
        UsuarioPrincipal adm = principal(40L, RolUsuario.ADMINISTRADOR, "74829105");
        UsuarioPrincipal rec = principal(30L, RolUsuario.RECEPCIONISTA, "48291637");

        mvc.perform(post("/api/v1/citas").with(user(pac)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/pacientes/familiares").with(user(pac)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/pacientes/familiares/700").with(user(pac)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/pagos/mercadopago/tarjeta").with(user(pac)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/doctor/consultas/500").with(user(doc)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/doctor/recetas").with(user(doc)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/doctor/citas/500/estado").with(user(doc)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/administrador/medicamentos").with(user(adm)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/administrador/medicamentos/1").with(user(adm)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/recepcionista/citas/500/pago").with(user(rec)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        // Webhook está exento de CSRF, pero exige firma HMAC -> devuelve 401 (no 403 CSRF)
        mvc.perform(post("/api/v1/pagos/mercadopago/webhook").contentType(MediaType.APPLICATION_JSON).content("{\"data\":{\"id\":\"1\"}}"))
                .andExpect(status().isUnauthorized());
    }
}
