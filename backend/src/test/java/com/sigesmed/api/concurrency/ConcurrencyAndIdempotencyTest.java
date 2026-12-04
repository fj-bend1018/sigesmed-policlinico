package com.sigesmed.api.concurrency;

import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.controller.DoctorClinicoController;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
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
import com.sigesmed.api.repository.PagoRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.security.UsuarioPrincipal;
import com.sigesmed.api.service.integracion.MercadoPagoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(DoctorClinicoController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class })
class ConcurrencyAndIdempotencyTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private ConsultaClinicaRepository consultaRepo;
    @MockitoBean private RecetaRepository recetaRepo;
    @MockitoBean private MedicamentoRepository medRepo;
    @MockitoBean private CitaRepository citaRepo;
    @MockitoBean private DoctorRepository doctorRepo;

    private Cita buildCita(Long citaId, Long userId) {
        Usuario u = new Usuario("70000010", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(u, "id", userId);
        Paciente p = new Paciente(u, "Maria", "Lopez", "Diaz", "70000010", LocalDate.of(1992, 3, 12), "m@test.pe");
        Especialidad esp = new Especialidad("Pediatria");
        Doctor d = new Doctor("Dra. Carmen", "CMP-100", Set.of(esp));
        ReflectionTestUtils.setField(d, "id", 10L);
        Horario h = new Horario(d, LocalDate.of(2026, 12, 20), LocalTime.of(10, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", citaId);
        return c;
    }

    @Test
    void crearPreferencia_dobleClicReutilizaPreferenciaSinDuplicarTransaccion() {
        CitaRepository mpCitaRepo = mock(CitaRepository.class);
        PagoRepository mpPagoRepo = mock(PagoRepository.class);
        PagoTransaccionRepository mpTxRepo = mock(PagoTransaccionRepository.class);
        MercadoPagoService service = new MercadoPagoService("TOK", "", "http://localhost:4200",
                mpCitaRepo, mpPagoRepo, mpTxRepo);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());

        Cita cita = buildCita(44L, 77L);
        when(mpCitaRepo.findByIdForUpdate(44L)).thenReturn(Optional.of(cita));

        List<PagoTransaccion> savedTxs = new ArrayList<>();
        when(mpTxRepo.findByCita_IdOrderByCreadoEnDesc(44L)).thenAnswer(inv -> List.copyOf(savedTxs));
        when(mpTxRepo.save(any(PagoTransaccion.class))).thenAnswer(inv -> {
            PagoTransaccion tx = inv.getArgument(0);
            savedTxs.add(tx);
            return tx;
        });

        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"id":"PREF-DBL-1","init_point":"https://mp/init","sandbox_init_point":"https://mp/sbx"}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.PreferenciaResult primero = service.crearPreferenciaParaUsuario(44L, new BigDecimal("40.00"), 77L);
        MercadoPagoService.PreferenciaResult segundo = service.crearPreferenciaParaUsuario(44L, new BigDecimal("40.00"), 77L);

        assertEquals("PREF-DBL-1", primero.preferenceId());
        assertEquals("PREF-DBL-1", segundo.preferenceId());
        assertEquals("https://mp/sbx", segundo.sandboxInitPoint());
        assertEquals(1, savedTxs.size(), "El doble clic no debe crear una segunda PagoTransaccion");
        verify(mpTxRepo, times(1)).save(any());
        server.verify();
    }

    @Test
    void crearPreferencia_citaYaConfirmada_devuelve409() {
        CitaRepository mpCitaRepo = mock(CitaRepository.class);
        PagoRepository mpPagoRepo = mock(PagoRepository.class);
        PagoTransaccionRepository mpTxRepo = mock(PagoTransaccionRepository.class);
        MercadoPagoService service = new MercadoPagoService("TOK", "", "http://localhost:4200",
                mpCitaRepo, mpPagoRepo, mpTxRepo);

        Cita cita = buildCita(45L, 77L);
        cita.confirmarConPago(new Pago("MERCADOPAGO", new BigDecimal("40.00"),
                com.sigesmed.api.domain.enums.EstadoPago.PAGADO, cita.getPaciente().getUsuario()));
        when(mpCitaRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(cita));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.crearPreferenciaParaUsuario(45L, new BigDecimal("40.00"), 77L));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        verify(mpTxRepo, never()).save(any());
    }

    @Test
    void verificarYWebhookDuplicado_devuelveMismoResultadoConUnSoloPago() {
        CitaRepository mpCitaRepo = mock(CitaRepository.class);
        PagoRepository mpPagoRepo = mock(PagoRepository.class);
        PagoTransaccionRepository mpTxRepo = mock(PagoTransaccionRepository.class);
        MercadoPagoService service = new MercadoPagoService("TOK", "sec", "http://localhost:4200",
                mpCitaRepo, mpPagoRepo, mpTxRepo);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());

        Cita cita = buildCita(60L, 88L);
        when(mpCitaRepo.findByIdForUpdate(60L)).thenReturn(Optional.of(cita));
        when(mpCitaRepo.findById(60L)).thenReturn(Optional.of(cita));

        AtomicReference<PagoTransaccion> committedTx = new AtomicReference<>();
        AtomicInteger pagoCounter = new AtomicInteger(0);
        when(mpTxRepo.findByExternalId("PAY-DUP-1")).thenAnswer(inv -> Optional.ofNullable(committedTx.get()));
        when(mpTxRepo.save(any(PagoTransaccion.class))).thenAnswer(inv -> {
            PagoTransaccion tx = inv.getArgument(0);
            committedTx.set(tx);
            return tx;
        });
        when(mpPagoRepo.save(any(Pago.class))).thenAnswer(inv -> {
            pagoCounter.incrementAndGet();
            return inv.getArgument(0);
        });

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-DUP-1"))
                .andRespond(withSuccess("""
                        {"status":"approved","external_reference":"60","transaction_amount":40.00}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.VerificacionResult primero = service.verificarYRegistrarPagoParaUsuario("PAY-DUP-1", 88L, "PACIENTE");
        MercadoPagoService.VerificacionResult webhookRep = service.verificarYRegistrarPago("PAY-DUP-1");
        MercadoPagoService.VerificacionResult verifyRep = service.verificarYRegistrarPagoParaUsuario("PAY-DUP-1", 88L, "PACIENTE");

        assertEquals("APROBADO", primero.estado());
        assertEquals("APROBADO", webhookRep.estado());
        assertEquals("APROBADO", verifyRep.estado());
        assertEquals(1, pagoCounter.get(), "Múltiples webhooks/verificaciones no deben duplicar Pago");
        verify(mpTxRepo, times(1)).save(any());
        assertEquals(EstadoCita.CONFIRMADA, cita.getEstado());
        server.verify();
    }

    @Test
    void verificarConcurrente_colisionUniqueExternalId_recuperaTransaccionSinDuplicarPago() {
        CitaRepository mpCitaRepo = mock(CitaRepository.class);
        PagoRepository mpPagoRepo = mock(PagoRepository.class);
        PagoTransaccionRepository mpTxRepo = mock(PagoTransaccionRepository.class);
        MercadoPagoService service = new MercadoPagoService("TOK", "sec", "http://localhost:4200",
                mpCitaRepo, mpPagoRepo, mpTxRepo);

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());

        Cita cita = buildCita(61L, 88L);
        PagoTransaccion yaConfirmadaPorOtroHilo = new PagoTransaccion(cita, "MERCADOPAGO_SANDBOX", "PAY-COL-2", null,
                "APROBADO", new BigDecimal("40.00"), "Estado MP: approved");

        when(mpCitaRepo.findByIdForUpdate(61L)).thenReturn(Optional.of(cita));
        when(mpTxRepo.findByExternalId("PAY-COL-2"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(yaConfirmadaPorOtroHilo));
        when(mpTxRepo.save(any(PagoTransaccion.class)))
                .thenThrow(new DataIntegrityViolationException("ux_pago_transaccion_external_id"));

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-COL-2"))
                .andRespond(withSuccess("""
                        {"status":"approved","external_reference":"61","transaction_amount":40.00}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.VerificacionResult res = service.verificarYRegistrarPagoParaUsuario("PAY-COL-2", 88L, "PACIENTE");

        assertEquals("APROBADO", res.estado());
        assertEquals(61L, res.citaId());
        verify(mpPagoRepo, never()).save(any());
        server.verify();
    }

    @Test
    void recetaEnviadaDosVeces_identicaDevuelve409_distintaPermiteGuardar() throws Exception {
        Usuario docUser = new Usuario("62948173", "h", RolUsuario.DOCTOR);
        ReflectionTestUtils.setField(docUser, "id", 100L);
        UsuarioPrincipal docPrincipal = new UsuarioPrincipal(docUser);

        Cita cita = buildCita(80L, 77L);
        Doctor doc = cita.getHorario().getDoctor();
        when(doctorRepo.findByUsuario_Id(100L)).thenReturn(Optional.of(doc));
        when(citaRepo.findById(80L)).thenReturn(Optional.of(cita));

        List<Receta> existing = new ArrayList<>();
        when(recetaRepo.findByCita_IdOrderByCreadoEnDesc(80L)).thenAnswer(inv -> List.copyOf(existing));
        when(recetaRepo.save(any(Receta.class))).thenAnswer(inv -> {
            Receta r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", (long) (existing.size() + 1));
            existing.add(r);
            return r;
        });

        String payloadIdentico = """
                {
                  "citaId": 80,
                  "diagnostico": "Amigdalitis aguda",
                  "indicacionesGenerales": "Reposar e hidratar",
                  "estado": "EMITIDA",
                  "items": [
                    {"nombreMedicamento": "Amoxicilina 500 mg", "dosis": "1 cap", "frecuencia": "c/8h", "duracion": "7 dias", "indicaciones": "Despues de comer"}
                  ]
                }
                """;

        // Primera emisión -> 200 OK
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(docPrincipal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadIdentico))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(1)));

        // Reenvío idéntico -> 409 Conflict (prevención de doble clic)
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(docPrincipal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadIdentico))
                .andExpect(status().isConflict());

        // Receta distinta en la misma cita -> 200 OK
        String payloadDistinto = """
                {
                  "citaId": 80,
                  "diagnostico": "Fiebre persistente",
                  "indicacionesGenerales": "Control termico",
                  "estado": "EMITIDA",
                  "items": [
                    {"nombreMedicamento": "Paracetamol 500 mg", "dosis": "1 tab", "frecuencia": "c/8h", "duracion": "3 dias", "indicaciones": "Si >38C"}
                  ]
                }
                """;
        mvc.perform(post("/api/v1/doctor/recetas")
                        .with(user(docPrincipal)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadDistinto))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id", is(2)));

        assertEquals(2, existing.size());
    }
}
