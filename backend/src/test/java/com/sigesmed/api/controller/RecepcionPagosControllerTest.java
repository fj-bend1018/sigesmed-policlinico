package com.sigesmed.api.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import com.sigesmed.api.service.PagoWalletCajaService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RecepcionPagosController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class })
class RecepcionPagosControllerTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private PagoTransaccionRepository txRepo;
    @MockitoBean private PagoWalletCajaService walletCajaService;

    private PagoTransaccion sampleTx(Long txId) {
        Usuario u = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente p = new Paciente(u, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen", "CMP-001", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), java.time.LocalTime.of(9, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", 15L);

        PagoTransaccion tx = new PagoTransaccion(c, "MERCADOPAGO_TARJETA", "MP-999111",
                "APROBADO", new BigDecimal("40.00"), "Estado MP: approved");
        ReflectionTestUtils.setField(tx, "id", txId);
        return tx;
    }

    @Test
    @WithMockUser(roles = "RECEPCIONISTA")
    void listarTransacciones_devuelveListaParaRecepcion() throws Exception {
        when(txRepo.findAllByOrderByCreadoEnDesc()).thenReturn(List.of(sampleTx(1L)));

        mvc.perform(get("/api/v1/recepcionista/transacciones"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].citaId").value(15))
                .andExpect(jsonPath("$[0].paciente").value("Ana Torres"))
                .andExpect(jsonPath("$[0].dni").value("70000001"))
                .andExpect(jsonPath("$[0].externalId").value("MP-999111"))
                .andExpect(jsonPath("$[0].estado").value("APROBADO"));
    }

    @Test
    @WithMockUser(roles = "RECEPCIONISTA")
    void detalleTransaccion_devuelve200Y404SiNoExiste() throws Exception {
        when(txRepo.findById(1L)).thenReturn(Optional.of(sampleTx(1L)));
        when(txRepo.findById(999L)).thenReturn(Optional.empty());

        mvc.perform(get("/api/v1/recepcionista/transacciones/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.monto").value(40.00));

        mvc.perform(get("/api/v1/recepcionista/transacciones/999"))
                .andExpect(status().isNotFound());
    }

    @Test
    void transacciones_sinSesionDevuelve401() throws Exception {
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/recepcionista/transacciones/1")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "PACIENTE")
    void transacciones_pacienteDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "DOCTOR")
    void transacciones_doctorDevuelve403() throws Exception {
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "RECEPCIONISTA")
    void detalleTransaccion_conCamposOpcionalesNulos_devuelveCadenasVacias() throws Exception {
        Cita c = sampleTx(1L).getCita();
        PagoTransaccion sinOpcionales = new PagoTransaccion(c, "EFECTIVO", null, "PENDIENTE", BigDecimal.TEN, null);
        ReflectionTestUtils.setField(sinOpcionales, "id", 2L);
        when(txRepo.findById(2L)).thenReturn(Optional.of(sinOpcionales));

        mvc.perform(get("/api/v1/recepcionista/transacciones/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.externalId").value(""))
                .andExpect(jsonPath("$.detalle").value(""));
    }

    @Test
    @WithMockUser(roles = "ADMINISTRADOR")
    void transacciones_adminSegunSecurityConfigDevuelve403() throws Exception {
        // Admin portal intenta listar transacciones en frontend, pero SecurityConfiguration limita /recepcionista/** a RECEPCIONISTA (bug documentado en QA)
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isForbidden());
    }
}
