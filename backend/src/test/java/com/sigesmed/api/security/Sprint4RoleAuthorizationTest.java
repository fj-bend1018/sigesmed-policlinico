package com.sigesmed.api.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.controller.DoctorClinicoController;
import com.sigesmed.api.controller.FarmaciaAdminController;
import com.sigesmed.api.controller.IntegracionesController;
import com.sigesmed.api.controller.PacienteModulosController;
import com.sigesmed.api.controller.RecepcionPagosController;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.ConsultaClinicaRepository;
import com.sigesmed.api.repository.DoctorRepository;
import com.sigesmed.api.repository.FamiliarPacienteRepository;
import com.sigesmed.api.repository.MedicamentoRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.service.PagoWalletCajaService;
import com.sigesmed.api.service.integracion.AsistenteService;
import com.sigesmed.api.service.integracion.DniRateLimiter;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import com.sigesmed.api.service.integracion.FeriadosService;
import com.sigesmed.api.service.integracion.MercadoPagoService;
import com.sigesmed.api.service.integracion.ProveedorDni;
import com.sigesmed.api.service.integracion.RxNormService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({
        DoctorClinicoController.class,
        FarmaciaAdminController.class,
        PacienteModulosController.class,
        RecepcionPagosController.class,
        IntegracionesController.class
})
@Import({ SecurityConfiguration.class, DniRateLimiter.class })
class Sprint4RoleAuthorizationTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private ConsultaClinicaRepository consultaRepo;
    @MockitoBean private RecetaRepository recetaRepo;
    @MockitoBean private MedicamentoRepository medRepo;
    @MockitoBean private CitaRepository citaRepo;
    @MockitoBean private DoctorRepository doctorRepo;
    @MockitoBean private PacienteRepository pacienteRepo;
    @MockitoBean private FamiliarPacienteRepository famRepo;
    @MockitoBean private PagoTransaccionRepository txRepo;
    @MockitoBean private PagoWalletCajaService walletCajaService;
    @MockitoBean private ProveedorDni proveedorDni;
    @MockitoBean private FeriadosService feriadosService;
    @MockitoBean private RxNormService rxNormService;
    @MockitoBean private AsistenteService asistenteService;
    @MockitoBean private MercadoPagoService mercadoPagoService;
    @MockitoBean private DocumentoExportService exportService;

    @Test
    void anonimoRecibe401EnModulosSprint4() throws Exception {
        mvc.perform(get("/api/v1/doctor/consultas/1")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/administrador/medicamentos")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/administrador/reportes/resumen")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/administrador/integraciones/estado")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/pacientes/familiares")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/pacientes/recetas")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "PACIENTE")
    void pacienteBloqueadoEnRutasClinicasFarmaciaYTransacciones() throws Exception {
        mvc.perform(get("/api/v1/doctor/consultas/1")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/medicamentos/rxnorm").param("q", "ibu")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/medicamentos")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/reportes/resumen")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/integraciones/estado")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "DOCTOR")
    void doctorBloqueadoEnRutasPacienteAdminYRecepcion() throws Exception {
        mvc.perform(get("/api/v1/pacientes/familiares")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/pacientes/recetas")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/medicamentos")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/administrador/integraciones/estado")).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/recepcionista/transacciones")).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/pagos/mercadopago/tarjeta")).andExpect(status().isForbidden());
    }
}
