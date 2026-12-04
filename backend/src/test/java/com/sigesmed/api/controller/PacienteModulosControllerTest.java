package com.sigesmed.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import com.sigesmed.api.domain.entity.FamiliarPaciente;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.entity.RecetaItem;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.FamiliarPacienteRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.security.UsuarioPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PacienteModulosController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class })
class PacienteModulosControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private PacienteRepository pacienteRepo;
    @MockitoBean private FamiliarPacienteRepository famRepo;
    @MockitoBean private RecetaRepository recetaRepo;

    private UsuarioPrincipal pacientePrincipal(Long userId, String dni) {
        Usuario u = new Usuario(dni, "hash", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(u, "id", userId);
        return new UsuarioPrincipal(u);
    }

    private Paciente buildPaciente(Long userId, Long pacienteId, String dni, String nombre) {
        Usuario u = new Usuario(dni, "hash", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(u, "id", userId);
        Paciente p = new Paciente(u, nombre, "Quispe", "Soto", dni, LocalDate.of(1996, 5, 10), dni + "@test.pe");
        ReflectionTestUtils.setField(p, "id", pacienteId);
        return p;
    }

    @Test
    void agregarFamiliar_conDniValido8DigitosDevuelve200() throws Exception {
        Paciente p = buildPaciente(10L, 100L, "70000001", "Ana");
        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));
        when(famRepo.save(any(FamiliarPaciente.class))).thenAnswer(inv -> {
            FamiliarPaciente saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 55L);
            return saved;
        });

        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"dni":"71234567","nombres":"Mateo","apellidos":"Quispe","parentesco":"Hijo","fechaNacimiento":"2020-03-14"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(55))
                .andExpect(jsonPath("$.dni").value("71234567"));
    }

    @Test
    void agregarFamiliar_dniInvalidoDevuelve400() throws Exception {
        Paciente p = buildPaciente(10L, 100L, "70000001", "Ana");
        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));

        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"1234567\",\"nombres\":\"Mateo\",\"apellidos\":\"Quispe\",\"parentesco\":\"Hijo\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001")))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"1234567A\",\"nombres\":\"Mateo\",\"apellidos\":\"Quispe\",\"parentesco\":\"Hijo\"}"))
                .andExpect(status().isBadRequest());

        verify(famRepo, never()).save(any());
    }

    @Test
    void listarFamiliares_devuelveSoloDelTitular() throws Exception {
        Paciente p = buildPaciente(10L, 100L, "70000001", "Ana");
        FamiliarPaciente fam = new FamiliarPaciente(p, "71234567", "Mateo", "Quispe", "Hijo", LocalDate.of(2020, 3, 14));
        ReflectionTestUtils.setField(fam, "id", 55L);

        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));
        when(famRepo.findByPacienteTitular_IdOrderByIdDesc(100L)).thenReturn(List.of(fam));

        mvc.perform(get("/api/v1/pacientes/familiares").with(user(pacientePrincipal(10L, "70000001"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(55))
                .andExpect(jsonPath("$[0].dni").value("71234567"))
                .andExpect(jsonPath("$[0].parentesco").value("Hijo"));
    }

    @Test
    void eliminarFamiliar_propioDevuelve200YElimina() throws Exception {
        Paciente p = buildPaciente(10L, 100L, "70000001", "Ana");
        FamiliarPaciente fam = new FamiliarPaciente(p, "71234567", "Mateo", "Quispe", "Hijo", null);
        ReflectionTestUtils.setField(fam, "id", 55L);

        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));
        when(famRepo.findById(55L)).thenReturn(Optional.of(fam));

        mvc.perform(delete("/api/v1/pacientes/familiares/55")
                        .with(user(pacientePrincipal(10L, "70000001")))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));

        verify(famRepo).delete(fam);
    }

    @Test
    void eliminarFamiliar_deOtroTitularDevuelve403YNoElimina() throws Exception {
        Paciente titularActual = buildPaciente(10L, 100L, "70000001", "Ana");
        Paciente otroTitular = buildPaciente(20L, 200L, "70000002", "Luis");
        FamiliarPaciente famAjeno = new FamiliarPaciente(otroTitular, "71234567", "Mateo", "Quispe", "Hijo", null);
        ReflectionTestUtils.setField(famAjeno, "id", 55L);

        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(titularActual));
        when(famRepo.findById(55L)).thenReturn(Optional.of(famAjeno));

        mvc.perform(delete("/api/v1/pacientes/familiares/55")
                        .with(user(pacientePrincipal(10L, "70000001")))
                        .with(csrf()))
                .andExpect(status().isForbidden());

        verify(famRepo, never()).delete(any());
    }

    @Test
    void eliminarFamiliar_inexistenteDevuelve404() throws Exception {
        Paciente titularActual = buildPaciente(10L, 100L, "70000001", "Ana");
        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(titularActual));
        when(famRepo.findById(999L)).thenReturn(Optional.empty());

        mvc.perform(delete("/api/v1/pacientes/familiares/999")
                        .with(user(pacientePrincipal(10L, "70000001")))
                        .with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void misRecetas_devuelveSoloRecetasDelPacienteAutenticado() throws Exception {
        Paciente p = buildPaciente(10L, 100L, "70000001", "Ana");
        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen Salazar", "CMP-0001", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.ATENDIDA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", 88L);

        Receta r = new Receta(c, doc, p, "Faringitis", "Tomar líquidos", "EMITIDA");
        ReflectionTestUtils.setField(r, "id", 15L);
        r.addItem(new RecetaItem(null, "Paracetamol 500 mg", "198440", "1 tab", "c/8h", "3 días", "Con agua"));

        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));
        when(recetaRepo.findByPaciente_IdOrderByCreadoEnDesc(100L)).thenReturn(List.of(r));

        mvc.perform(get("/api/v1/pacientes/recetas").with(user(pacientePrincipal(10L, "70000001"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(15))
                .andExpect(jsonPath("$[0].citaId").value(88))
                .andExpect(jsonPath("$[0].doctor").value("Dra. Carmen Salazar"))
                .andExpect(jsonPath("$[0].items[0].nombre").value("Paracetamol 500 mg"));

        verify(recetaRepo).findByPaciente_IdOrderByCreadoEnDesc(100L);
    }

    @Test
    void endpointsPacienteModulos_sinSesionYOtrosRoles() throws Exception {
        mvc.perform(get("/api/v1/pacientes/familiares")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/pacientes/recetas")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "DOCTOR")
    void endpointsPacienteModulos_doctorDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/pacientes/familiares")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/pacientes/recetas")).andExpect(status().isForbidden());
    }

    @Test
    void agregarYEliminarFamiliar_validacionesCamposYParentescoOpcional() throws Exception {
        Paciente p = buildPaciente(10L, 100L, "70000001", "Ana");
        when(pacienteRepo.findByUsuario_Id(10L)).thenReturn(Optional.of(p));
        when(famRepo.save(any())).thenAnswer(inv -> {
            FamiliarPaciente saved = inv.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 66L);
            return saved;
        });

        // Parentesco vacío -> default "Familiar"
        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"71234567\",\"nombres\":\"Lucia\",\"apellidos\":\"Perez\",\"parentesco\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(66));

        // Parentesco > 60 chars y nombres vacíos -> 400
        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"71234567\",\"nombres\":\"\",\"apellidos\":\"Perez\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"71234567\",\"nombres\":\"Lucia\",\"apellidos\":\"Perez\",\"parentesco\":\"" + "P".repeat(61) + "\"}"))
                .andExpect(status().isBadRequest());

        // Eliminar familiar con ID <= 0 -> 400
        mvc.perform(delete("/api/v1/pacientes/familiares/0")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf()))
                .andExpect(status().isBadRequest());

        // Nombres > 120, apellidos vacíos/largo > 120, misRecetas con diagnóstico null, e inputs nulos directos
        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"71234567\",\"nombres\":\"" + "N".repeat(121) + "\",\"apellidos\":\"Perez\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"71234567\",\"nombres\":\"Lucia\",\"apellidos\":\"\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/pacientes/familiares")
                        .with(user(pacientePrincipal(10L, "70000001"))).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dni\":\"71234567\",\"nombres\":\"Lucia\",\"apellidos\":\"" + "A".repeat(121) + "\"}"))
                .andExpect(status().isBadRequest());

        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen Salazar", "CMP-0001", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.ATENDIDA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", 89L);
        Receta recSinDx = new Receta(c, doc, p, null, "Tomar agua", "EMITIDA");
        ReflectionTestUtils.setField(recSinDx, "id", 16L);
        when(recetaRepo.findByPaciente_IdOrderByCreadoEnDesc(100L)).thenReturn(List.of(recSinDx));
        mvc.perform(get("/api/v1/pacientes/recetas").with(user(pacientePrincipal(10L, "70000001"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].diagnostico").value(""));

        PacienteModulosController direct = new PacienteModulosController(pacienteRepo, famRepo, recetaRepo);
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.agregarFamiliar(null, pacientePrincipal(10L, "70000001")));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.agregarFamiliar(new PacienteModulosController.FamiliarInput(null, "Ana", "Paz", null, null),
                        pacientePrincipal(10L, "70000001")));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.agregarFamiliar(new PacienteModulosController.FamiliarInput("71234567", null, null, null, null),
                        pacientePrincipal(10L, "70000001")));
        org.junit.jupiter.api.Assertions.assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> direct.eliminarFamiliar(null, pacientePrincipal(10L, "70000001")));
    }
}
