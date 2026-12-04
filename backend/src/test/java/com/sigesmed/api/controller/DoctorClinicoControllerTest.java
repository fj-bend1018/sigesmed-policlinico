package com.sigesmed.api.controller;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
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
    void verFicha_doctorAjenoDevuelve403() throws Exception {
        Doctor doctorA = buildDoctor(5L, "Dra. Carmen Salazar", "CMP-0001");
        Doctor doctorB = buildDoctor(99L, "Dr. Intruso", "CMP-0099");
        Cita citaDeA = buildCita(20L, doctorA);

        when(doctorRepo.findByUsuario_Id(200L)).thenReturn(Optional.of(doctorB));
        when(citaRepo.findById(20L)).thenReturn(Optional.of(citaDeA));
        when(consultaRepo.findByCita_Id(20L)).thenReturn(Optional.empty());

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
}
