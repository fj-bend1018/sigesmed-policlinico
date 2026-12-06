package com.sigesmed.api.security;

import static org.hamcrest.Matchers.lessThan;
import static org.mockito.ArgumentMatchers.any;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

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
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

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
        IntegracionesController.class,
        PacienteModulosController.class,
        RecepcionistaController.class,
        RecepcionPagosController.class
})
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class, DniRateLimiter.class })
class InputValidationFuzzTest {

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
    @MockitoBean private ProveedorDni proveedorDni;
    @MockitoBean private FeriadosService feriadosService;
    @MockitoBean private RxNormService rxNormService;
    @MockitoBean private AsistenteService asistenteService;
    @MockitoBean private MercadoPagoService mercadoPagoService;
    @MockitoBean private PagoWalletCajaService pagoWalletCajaService;
    @MockitoBean private DocumentoExportService exportService;

    private UsuarioPrincipal pac;
    private UsuarioPrincipal doc;
    private UsuarioPrincipal adm;
    private UsuarioPrincipal rec;

    private UsuarioPrincipal principal(Long id, RolUsuario rol, String dni) {
        Usuario u = new Usuario(dni, "h", rol);
        ReflectionTestUtils.setField(u, "id", id);
        return new UsuarioPrincipal(u);
    }

    @BeforeEach
    void setUp() {
        dniRateLimiter.reset();
        pac = principal(10L, RolUsuario.PACIENTE, "70000001");
        doc = principal(20L, RolUsuario.DOCTOR, "62948173");
        rec = principal(30L, RolUsuario.RECEPCIONISTA, "48291637");
        adm = principal(40L, RolUsuario.ADMINISTRADOR, "74829105");

        Usuario pu = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(pu, "id", 10L);
        Paciente p = new Paciente(pu, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        ReflectionTestUtils.setField(p, "id", 100L);

        Especialidad esp = new Especialidad("Pediatría");
        Usuario du = new Usuario("62948173", "h", RolUsuario.DOCTOR);
        ReflectionTestUtils.setField(du, "id", 20L);
        Doctor d = new Doctor("Dra. Carmen", "CMP-001", Set.of(esp));
        ReflectionTestUtils.setField(d, "id", 200L);
        d.vincularUsuario(du, "c@test.pe");

        Horario h = new Horario(d, LocalDate.of(2026, 12, 15), LocalTime.of(9, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", 500L);

        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));
        when(doctorRepo.findByUsuario_Id(20L)).thenReturn(Optional.of(d));
        when(citaRepo.findById(500L)).thenReturn(Optional.of(c));
        when(famRepo.save(any(FamiliarPaciente.class))).thenAnswer(inv -> {
            FamiliarPaciente f = inv.getArgument(0);
            ReflectionTestUtils.setField(f, "id", 1L);
            return f;
        });
        when(medRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(asistenteService.consultar(anyString())).thenReturn(new AsistenteService.AsistenteResponse("ok", "FAQ", false));
    }

    private void assertNever500(MockHttpServletRequestBuilder req) throws Exception {
        mvc.perform(req).andExpect(status().is(lessThan(500)));
    }

    @Test
    void fuzzCuerposVaciosNullTiposEquivocadosYCadenas10MilCaracteres_nunca500() throws Exception {
        String long10k = "A".repeat(10_000);
        String unicodeEmoji = "🩺 José Ñoño 😀 <script>alert(1)</script> ' OR 1=1 --";

        List<String> postEndpointsDoc = List.of("/api/v1/doctor/recetas");
        for (String ep : postEndpointsDoc) {
            assertNever500(post(ep).with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(""));
            assertNever500(post(ep).with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
            assertNever500(post(ep).with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("null"));
            assertNever500(post(ep).with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"citaId\":\"no-num\",\"items\":[]}"));
            assertNever500(post(ep).with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"citaId\":500,\"diagnostico\":\"" + long10k + "\",\"items\":[{\"nombreMedicamento\":\"Paracetamol\",\"dosis\":\"1\",\"frecuencia\":\"c/8h\",\"duracion\":\"3d\"}]}"));
        }

        // Doctor consulta PUT fuzz
        assertNever500(put("/api/v1/doctor/consultas/500").with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(""));
        assertNever500(put("/api/v1/doctor/consultas/500").with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
        assertNever500(put("/api/v1/doctor/consultas/500").with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivoConsulta\":\"" + long10k + "\"}"));
        assertNever500(put("/api/v1/doctor/consultas/500").with(user(doc)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"motivoConsulta\":\"" + unicodeEmoji + "\",\"notasClinicas\":\"" + unicodeEmoji + "\",\"diagnostico\":\"Control\",\"finalizar\":false}"));
        assertNever500(get("/api/v1/doctor/consultas/-1").with(user(doc)));
        assertNever500(get("/api/v1/doctor/consultas/" + Long.MAX_VALUE).with(user(doc)));
        assertNever500(get("/api/v1/doctor/consultas/abc").with(user(doc)));

        // Familiares POST & DELETE fuzz
        assertNever500(post("/api/v1/pacientes/familiares").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(""));
        assertNever500(post("/api/v1/pacientes/familiares").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
        assertNever500(post("/api/v1/pacientes/familiares").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"dni\":\"71234567\",\"nombres\":\"" + long10k + "\",\"apellidos\":\"Test\",\"parentesco\":\"Hijo\"}"));
        assertNever500(post("/api/v1/pacientes/familiares").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"dni\":\"71234567\",\"nombres\":\"" + unicodeEmoji + "\",\"apellidos\":\"' OR 1=1 --\",\"parentesco\":\"Hijo\"}"));
        assertNever500(delete("/api/v1/pacientes/familiares/-5").with(user(pac)).with(csrf()));
        assertNever500(delete("/api/v1/pacientes/familiares/" + Long.MAX_VALUE).with(user(pac)).with(csrf()));

        // Farmacia & Reportes Admin fuzz
        assertNever500(post("/api/v1/administrador/medicamentos").with(user(adm)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(""));
        assertNever500(post("/api/v1/administrador/medicamentos").with(user(adm)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"codigo\":\"MED-X\",\"nombre\":\"" + long10k + "\",\"stock\":-5,\"precio\":-1}"));
        assertNever500(post("/api/v1/administrador/medicamentos").with(user(adm)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"codigo\":\"MED-X\",\"nombre\":\"Test\",\"stock\":\"muchos\"}"));
        assertNever500(put("/api/v1/administrador/medicamentos/-1").with(user(adm)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
        assertNever500(get("/api/v1/administrador/reportes/resumen").param("desde", "2026-99-99").with(user(adm)));
        assertNever500(get("/api/v1/administrador/reportes/citas.xlsx").param("desde", "invalid").with(user(adm)));

        // Pagos, Integraciones, Disponibilidad & Core IDs fuzz
        assertNever500(post("/api/v1/pagos/mercadopago/tarjeta").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
        assertNever500(post("/api/v1/pagos/mercadopago/tarjeta").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"citaId\":-1,\"token\":\"\",\"paymentMethodId\":\"\",\"cuotas\":-10}"));
        assertNever500(get("/api/v1/pagos/mercadopago/verificar").param("paymentId", "").with(user(pac)));
        assertNever500(get("/api/v1/pagos/mercadopago/verificar").param("paymentId", long10k).with(user(pac)));
        assertNever500(post("/api/v1/asistente/consultar").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"pregunta\":\"" + long10k + "\"}"));
        assertNever500(get("/api/v1/feriados/-10"));
        assertNever500(get("/api/v1/feriados/abc"));
        assertNever500(get("/api/v1/integraciones/dni/abc"));
        assertNever500(get("/api/v1/integraciones/dni/" + "' OR 1=1 --"));
        assertNever500(get("/api/v1/citas/-1").with(user(pac)));
        assertNever500(get("/api/v1/citas/" + Long.MAX_VALUE).with(user(pac)));
        assertNever500(get("/api/v1/recepcionista/transacciones/-1").with(user(rec)));
        assertNever500(get("/api/v1/administrador/transacciones/" + Long.MAX_VALUE).with(user(adm)));
        assertNever500(post("/api/v1/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
        assertNever500(post("/api/v1/citas").with(user(pac)).with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"));
    }
}
