package com.sigesmed.api.controller;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.ConsultaClinica;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Medicamento;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.RecetaItem;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.ConsultaClinicaRepository;
import com.sigesmed.api.repository.DoctorRepository;
import com.sigesmed.api.repository.MedicamentoRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.security.UsuarioPrincipal;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DoctorClinicoController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class })
class DoctorClinicoControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private ConsultaClinicaRepository consultaRepo;
    @MockitoBean private RecetaRepository recetaRepo;
    @MockitoBean private MedicamentoRepository medRepo;
    @MockitoBean private CitaRepository citaRepo;
    @MockitoBean private DoctorRepository doctorRepo;

    private UsuarioPrincipal doctorPrincipal(Long userId, String dni) {
        Usuario u = new Usuario(dni, "hash", RolUsuario.DOCTOR);
        ReflectionTestUtils.setField(u, "id", userId);
        return new UsuarioPrincipal(u);
    }

    private Doctor buildDoctor(Long docId, String nombre, String cmp) {
        Especialidad esp = new Especialidad("Pediatría general");
        ReflectionTestUtils.setField(esp, "id", 1L);
        Doctor doc = new Doctor(nombre, cmp, Set.of(esp));
        ReflectionTestUtils.setField(doc, "id", docId);
        return doc;
    }

    private Cita buildCita(Long citaId, Doctor doc) {
        Usuario pu = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(pu, "id", 500L);
        Paciente p = new Paciente(pu, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        ReflectionTestUtils.setField(p, "id", 300L);
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));
        ReflectionTestUtils.setField(h, "id", 10L);
        Cita c = new Cita(p, h, doc.getEspecialidades().iterator().next(), EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", citaId);
        return c;
    }

    @Test
    void verFicha_devuelve200ParaDoctorPropietarioSinFichaPrevia() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Cita citaDeA = buildCita(20L, doctorA);
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(consultaRepo.findByCita_Id(20L)).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/doctor/consultas/20").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citaId").value(20))
                .andExpect(jsonPath("$.paciente").value("Ana Torres"))
                .andExpect(jsonPath("$.dni").value("70000001"))
                .andExpect(jsonPath("$.motivoConsulta").value(""))
                .andExpect(jsonPath("$.finalizada").value(false));
    }

    @Test
    void verFicha_devuelve200ConDatosGuardados() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Cita citaDeA = buildCita(20L, doctorA);
        ConsultaClinica consulta = new ConsultaClinica(citaDeA);
        consulta.setMotivoConsulta("Fiebre alta");
        consulta.setNotasClinicas("38.5C");
        consulta.setDiagnostico("Faringitis");
        consulta.setFinalizada(true);

        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(consultaRepo.findByCita_Id(20L)).thenReturn(Optional.of(consulta));

        mvc.perform(get("/api/v1/doctor/consultas/20").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motivoConsulta").value("Fiebre alta"))
                .andExpect(jsonPath("$.notasClinicas").value("38.5C"))
                .andExpect(jsonPath("$.diagnostico").value("Faringitis"))
                .andExpect(jsonPath("$.finalizada").value(true));
    }

    @Test
    void guardarFicha_borradorNoCambiaEstadoCita() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Cita citaDeA = buildCita(20L, doctorA);
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(consultaRepo.findByCita_Id(20L)).thenReturn(Optional.empty());
        when(consultaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(put("/api/v1/doctor/consultas/20")
                        .with(user(doctorPrincipal(100L, "62948173")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"motivoConsulta":"Tos seca","notasClinicas":"Sin sibilancias","diagnostico":"Bronquitis leve","finalizar":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.citaId").value(20))
                .andExpect(jsonPath("$.finalizada").value(false));

        assertEquals(EstadoCita.RESERVADA, citaDeA.getEstado());
        verify(citaRepo, never()).save(any());
    }

    @Test
    void guardarFicha_finalizarPasaCitaAAtendida() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Cita citaDeA = buildCita(20L, doctorA);
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(consultaRepo.findByCita_Id(20L)).thenReturn(Optional.empty());
        when(consultaRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mvc.perform(put("/api/v1/doctor/consultas/20")
                        .with(user(doctorPrincipal(100L, "62948173")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"motivoConsulta":"Dolor garganta","notasClinicas":"Estable","diagnostico":"Amigdalitis","finalizar":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalizada").value(true));

        assertEquals(EstadoCita.ATENDIDA, citaDeA.getEstado());
        verify(citaRepo).save(citaDeA);
    }

    @Test
    void verFicha_citaInexistenteDevuelve404() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(999L)).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/doctor/consultas/999").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void verFicha_doctorAjenoDevuelve403() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Doctor doctorB = buildDoctor(99L, "Dr. Intruso", "CMP-0099");
        Cita citaDeA = buildCita(20L, doctorA);

        when(doctorRepo.findByUsuario_Id(200L)).thenReturn(Optional.of(doctorB));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));

        mvc.perform(get("/api/v1/doctor/consultas/20").with(user(doctorPrincipal(200L, "62948199"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void guardarFicha_doctorAjenoDevuelve403() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Doctor doctorB = buildDoctor(99L, "Dr. Intruso", "CMP-0099");
        Cita citaDeA = buildCita(20L, doctorA);

        when(doctorRepo.findByUsuario_Id(200L)).thenReturn(Optional.of(doctorB));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));

        mvc.perform(put("/api/v1/doctor/consultas/20")
                        .with(user(doctorPrincipal(200L, "62948199")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"motivoConsulta":"Fiebre","notasClinicas":"Control","diagnostico":"Resfrío","finalizar":false}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void emitirReceta_doctorAjenoDevuelve403() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Doctor doctorB = buildDoctor(99L, "Dr. Intruso", "CMP-0099");
        Cita citaDeA = buildCita(20L, doctorA);

        when(doctorRepo.findByUsuario_Id(200L)).thenReturn(Optional.of(doctorB));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(200L, "62948199")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"citaId":20,"diagnostico":"Resfrío","indicacionesGenerales":"Reposo","estado":"EMITIDA","items":[{"nombreMedicamento":"Paracetamol","dosis":"500mg","frecuencia":"c/8h","duracion":"3 días"}]}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void emitirReceta_conMedicamentoYItemsValidosDevuelveEstadoEmitida() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Cita citaDeA = buildCita(20L, doctorA);
        Medicamento med = new Medicamento("MED-001", "723", "Amoxicilina 500 mg", "Cápsula", 84, new BigDecimal("1.20"), null);
        ReflectionTestUtils.setField(med, "id", 1L);

        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(medRepo.findById(1L)).thenReturn(Optional.of(med));
        when(recetaRepo.save(any(Receta.class))).thenAnswer(inv -> {
            Receta saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 77L);
            return saved;
        });

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"citaId":20,"diagnostico":"Infección respiratoria","indicacionesGenerales":"Tomar agua","items":[{"medicamentoId":1,"nombreMedicamento":"Amoxicilina 500 mg","rxcui":"723","dosis":"1 cáp","frecuencia":"c/8h","duracion":"7 días","indicaciones":"Después de comer"}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(77))
                .andExpect(jsonPath("$.estado").value("EMITIDA"));

        ArgumentCaptor<Receta> captor = ArgumentCaptor.forClass(Receta.class);
        verify(recetaRepo).save(captor.capture());
        assertEquals(1, captor.getValue().getItems().size());
        assertEquals(med, captor.getValue().getItems().getFirst().getMedicamento());
    }

    @Test
    void emitirReceta_sinMedicamentoIdTambienFunciona() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Cita citaDeA = buildCita(20L, doctorA);

        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(recetaRepo.save(any(Receta.class))).thenAnswer(inv -> {
            Receta saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 78L);
            return saved;
        });

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"citaId":20,"diagnostico":"Fiebre","indicacionesGenerales":"Control","items":[{"nombreMedicamento":"Acetaminophen 500 MG Oral Tablet","rxcui":"198440","dosis":"1 tab","frecuencia":"c/8h","duracion":"3 días","indicaciones":""}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(78))
                .andExpect(jsonPath("$.estado").value("EMITIDA"));

        verify(medRepo, never()).findById(any());
    }

    @Test
    void emitirReceta_sinItemsDevuelve400() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"citaId":20,"diagnostico":"Fiebre","indicacionesGenerales":"Reposo","items":[]}
                                """))
                .andExpect(status().isBadRequest());

        verify(recetaRepo, never()).save(any());
    }

    @Test
    void emitirReceta_citaInexistenteDevuelve404() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doctorA));
        when(citaRepo.findById(999L)).thenReturn(Optional.empty());

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"citaId":999,"diagnostico":"Fiebre","items":[{"nombreMedicamento":"Paracetamol","dosis":"500mg","frecuencia":"c/8h","duracion":"3d"}]}
                                """))
                .andExpect(status().isNotFound());
    }

    @Test
    void stockPoli_devuelveListaMedicamentos() throws Exception {
        Medicamento med = new Medicamento("MED-001", "723", "Amoxicilina 500 mg", "Cápsula", 84, new BigDecimal("1.20"), null);
        when(medRepo.findAllByOrderByNombreAsc()).thenReturn(List.of(med));

        mvc.perform(get("/api/v1/doctor/medicamentos-stock").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].codigo", is("MED-001")));
    }

    @Test
    void consultas_sinSesionDevuelve401() throws Exception {
        mvc.perform(get("/api/v1/doctor/consultas/20")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/doctor/consultas/20").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/doctor/recetas").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "PACIENTE")
    void consultas_pacienteDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/doctor/consultas/20")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/doctor/recetas").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void consultas_administradorDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/doctor/consultas/20")).andExpect(status().isForbidden());
    }

    @Test
    void clinico_ramasValidacionLongitudPerfilDuplicadoYIdInvalido() throws Exception {
        // Perfil de médico no vinculado -> 403
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.empty());
        mvc.perform(get("/api/v1/doctor/consultas/20").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isForbidden());

        // Con doctor vinculado
        Doctor doc = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doc));

        // citaId <= 0 -> 400
        mvc.perform(get("/api/v1/doctor/consultas/0").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isBadRequest());

        // Longitud excesiva en motivoConsulta -> 400
        mvc.perform(put("/api/v1/doctor/consultas/20")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"motivoConsulta\":\"" + "a".repeat(301) + "\",\"finalizar\":false}"))
                .andExpect(status().isBadRequest());

        // Cita sin horario/doctor -> 403
        Cita citaSinHorario = buildCita(21L, doc);
        ReflectionTestUtils.setField(citaSinHorario, "horario", null);
        when(citaRepo.findById(21L)).thenReturn(Optional.of(citaSinHorario));
        mvc.perform(get("/api/v1/doctor/consultas/21").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isForbidden());

        // Emitir receta: id inválido, estado inválido, item incompleto -> 400
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":0,\"items\":[{\"nombreMedicamento\":\"X\"}]}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"estado\":\"ANULADA\",\"items\":[{\"nombreMedicamento\":\"Paracetamol\",\"dosis\":\"500mg\",\"frecuencia\":\"c/8h\",\"duracion\":\"3d\"}]}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"items\":[{\"nombreMedicamento\":\"Paracetamol\",\"dosis\":\" \",\"frecuencia\":\"c/8h\",\"duracion\":\"3d\"}]}"))
                .andExpect(status().isBadRequest());

        // Receta duplicada -> 409
        Cita citaPropia = buildCita(20L, doc);
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaPropia));
        Receta existente = new Receta(citaPropia, doc, citaPropia.getPaciente(), "Fiebre", null, "BORRADOR");
        existente.addItem(new RecetaItem(null, "Paracetamol", null, "500mg", "c/8h", "3d", null));
        when(recetaRepo.findByCita_IdOrderByCreadoEnDesc(20L)).thenReturn(List.of(existente));

        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"diagnostico\":\"Fiebre\",\"estado\":\"BORRADOR\",\"items\":[{\"nombreMedicamento\":\"Paracetamol\",\"dosis\":\"500mg\",\"frecuencia\":\"c/8h\",\"duracion\":\"3d\"}]}"))
                .andExpect(status().isConflict());

        // Consulta existente con campos null -> strings vacíos en verFicha
        ConsultaClinica consultaVacia = new ConsultaClinica(citaPropia);
        when(consultaRepo.findByCita_Id(20L)).thenReturn(Optional.of(consultaVacia));
        mvc.perform(get("/api/v1/doctor/consultas/20").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.motivoConsulta").value(""))
                .andExpect(jsonPath("$.notasClinicas").value(""))
                .andExpect(jsonPath("$.diagnostico").value(""));

        // Items null o sin nombreMedicamento o duración -> 400
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"items\":[{\"nombreMedicamento\":\"  \",\"dosis\":\"1\",\"frecuencia\":\"c/8h\",\"duracion\":\"3d\"}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"items\":[{\"nombreMedicamento\":\"Ibu\",\"dosis\":\"1\",\"frecuencia\":\" \",\"duracion\":\"3d\"}]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"items\":[{\"nombreMedicamento\":\"Ibu\",\"dosis\":\"1\",\"frecuencia\":\"c/8h\",\"duracion\":\" \"}]}"))
                .andExpect(status().isBadRequest());

        // Llamadas directas e invariantes nulas: u == null, in == null, item == null, horario.doctor == null, medicamentoId no hallado, estado explícito EMITIDA
        DoctorClinicoController direct = new DoctorClinicoController(consultaRepo, recetaRepo, medRepo, citaRepo, doctorRepo);
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.verFicha(20L, null));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.guardarFicha(20L, null, doctorPrincipal(100L, "62948173")));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.emitir(null, doctorPrincipal(100L, "62948173")));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.verFicha(null, doctorPrincipal(100L, "62948173")));

        java.util.List<DoctorClinicoController.ItemInput> listWithNullItem = new java.util.ArrayList<>();
        listWithNullItem.add(null);
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.emitir(new DoctorClinicoController.RecetaInput(20L, "Dx", "Ind", " ", listWithNullItem),
                        doctorPrincipal(100L, "62948173")));

        Horario hSinDoc = new Horario(new com.sigesmed.api.domain.entity.ServicioComplementario("Eco"),
                LocalDate.of(2026, 12, 12), LocalTime.of(9, 0));
        Cita cSinDoc = new Cita(citaPropia.getPaciente(), hSinDoc, hSinDoc.getServicioComplementario(), EstadoCita.RESERVADA, OffsetDateTime.now());
        when(citaRepo.findById(22L)).thenReturn(Optional.of(cSinDoc));
        mvc.perform(get("/api/v1/doctor/consultas/22").with(user(doctorPrincipal(100L, "62948173"))))
                .andExpect(status().isForbidden());

        when(medRepo.findById(999L)).thenReturn(Optional.empty());
        when(recetaRepo.findByCita_IdOrderByCreadoEnDesc(20L)).thenReturn(List.of());
        when(recetaRepo.save(any(Receta.class))).thenAnswer(inv -> {
            Receta saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 88L);
            return saved;
        });
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(doctorPrincipal(100L, "62948173"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"citaId\":20,\"diagnostico\":\"Control\",\"estado\":\"EMITIDA\",\"items\":[{\"medicamentoId\":999,\"nombreMedicamento\":\"Otro\",\"dosis\":\"1\",\"frecuencia\":\"c/8h\",\"duracion\":\"5d\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.estado").value("EMITIDA"));
    }
}
