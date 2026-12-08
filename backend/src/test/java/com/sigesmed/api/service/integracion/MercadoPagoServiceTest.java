package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.entity.ServicioComplementario;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.dto.pago.PagoTarjetaRequest;
import com.sigesmed.api.dto.pago.PagoWalletRequest;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.PagoRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class MercadoPagoServiceTest {

    private static final String NOTIFICATION_URL = "https://sigesmed-policlinico.onrender.com/api/v1/pagos/mercadopago/webhook";
    private static final String IDEMPOTENCY_KEY = "00000000-0000-4000-8000-000000000042";

    private CitaRepository citaRepo;
    private PagoRepository pagoRepo;
    private PagoTransaccionRepository txRepo;

    @BeforeEach
    void setUp() {
        citaRepo = mock(CitaRepository.class);
        pagoRepo = mock(PagoRepository.class);
        txRepo = mock(PagoTransaccionRepository.class);
    }

    private MercadoPagoService buildService(String token, String secret) {
        return new MercadoPagoService(token, secret, false, NOTIFICATION_URL, "PUBLIC_KEY",
                new BigDecimal("40.00"), new BigDecimal("35.00"), Clock.systemUTC(),
                citaRepo, pagoRepo, txRepo);
    }

    private MockRestServiceServer attachMockServer(MercadoPagoService service) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        return server;
    }

    private MercadoPagoService.VerificacionResult respondToWebhook(String paymentId, Long appointmentId,
            Cita appointment, PagoTransaccion transaction, String responseJson) {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        when(txRepo.findByExternalId(paymentId)).thenReturn(Optional.empty());
        when(citaRepo.findByIdForUpdate(appointmentId)).thenReturn(Optional.ofNullable(appointment));
        when(citaRepo.findById(appointmentId)).thenReturn(Optional.ofNullable(appointment));
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(appointmentId))
                .thenReturn(transaction == null ? List.of() : List.of(transaction));
        when(txRepo.save(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/" + paymentId))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));
        MercadoPagoService.VerificacionResult result = service.verificarYRegistrarPago(paymentId);
        server.verify();
        return result;
    }

    private MercadoPagoService.PaymentResult submitCardWith(ResponseCreator response) {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(txRepo.save(any(PagoTransaccion.class))).thenAnswer(invocation -> invocation.getArgument(0));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(response);
        MercadoPagoService.PaymentResult result = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "card-token", "visa", 1), 50L, IDEMPOTENCY_KEY);
        server.verify();
        return result;
    }

    private Cita buildCita(Long citaId, Long patientUserId) {
        Usuario user = new Usuario("70000001", "encoded", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(user, "id", patientUserId);
        Paciente patient = new Paciente(user, "Ana", "Torres", "Vega", "70000001",
                LocalDate.of(1995, 1, 1), "ana@example.test");
        Especialidad specialty = new Especialidad("Pediatría");
        Doctor doctor = new Doctor("Dra. Carmen", "CMP-001", Set.of(specialty));
        Horario schedule = new Horario(doctor, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));
        Cita appointment = new Cita(patient, schedule, specialty, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(appointment, "id", citaId);
        return appointment;
    }

    @Test
    void configuracionPago_calculaTarifaEnServidor_yCompruebaTitular() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(appointment));

        MercadoPagoService.PaymentConfiguration config = service.configuracionPago(10L, 50L);

        assertTrue(config.tarjetaDisponible());
        assertEquals("PUBLIC_KEY", config.publicKey());
        assertEquals(new BigDecimal("40.00"), config.monto());
        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> service.configuracionPago(10L, 99L));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        ServicioComplementario serviceItem = new ServicioComplementario("Laboratorio clínico");
        Horario serviceSchedule = new Horario(serviceItem, LocalDate.of(2026, 12, 10), LocalTime.of(10, 0));
        Cita complementary = new Cita(appointment.getPaciente(), serviceSchedule, serviceItem,
                EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(complementary, "id", 11L);
        when(citaRepo.findById(11L)).thenReturn(Optional.of(complementary));
        assertEquals(new BigDecimal("35.00"), service.configuracionPago(11L, 50L).monto());
    }

    @Test
    void configuracionDeshabilitadaNoExponeLaClavePublica_yUsaTarifaPredeterminadaSegura() {
        MercadoPagoService service = new MercadoPagoService(null, null, false, null, null, null, null,
                null, citaRepo, pagoRepo, txRepo);
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(appointment));

        MercadoPagoService.PaymentConfiguration configuration = service.configuracionPago(10L, 50L);

        assertFalse(service.isConfigurado());
        assertFalse(configuration.tarjetaDisponible());
        assertEquals("", configuration.publicKey());
        assertEquals(new BigDecimal("40.00"), configuration.monto());
        MercadoPagoService.PaymentConfiguration noEndpoint = new MercadoPagoService.PaymentConfiguration(false, "", null);
        assertFalse(noEndpoint.tarjetaDisponible());
    }

    @Test
    void webhookNuncaFallaConErroresDelProveedor_400_500_yRespuestaIlegible() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        when(txRepo.findByExternalId(any())).thenReturn(Optional.empty());

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/BAD-ID"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        assertEquals("IGNORADO", service.verificarYRegistrarPago("BAD-ID").estado());

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/DOWN"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertEquals("PENDIENTE", service.verificarYRegistrarPago("DOWN").estado());

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/ODD"))
                .andRespond(withSuccess("<html>no es json</html>", MediaType.TEXT_HTML));
        assertEquals("PENDIENTE", service.verificarYRegistrarPago("ODD").estado());
        server.verify();
    }

    @Test
    void tarjetaEnvíaTokenIdempotenciaImporteServidorYNotificacion_yConfirmaLaCitaSiElProveedorApruebaAlInstante() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(pagoRepo.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer ACCESS_MOCK"))
                .andExpect(header("X-Idempotency-Key", IDEMPOTENCY_KEY))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("\"token\":\"card-token\""),
                        org.hamcrest.Matchers.containsString("\"transaction_amount\":40.00"),
                        org.hamcrest.Matchers.containsString("\"external_reference\":\"10\""),
                        org.hamcrest.Matchers.containsString("\"notification_url\":\"" + NOTIFICATION_URL + "\""),
                        org.hamcrest.Matchers.containsString("\"email\":\"ana@example.test\""),
                        org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("cardNumber")))))
                .andRespond(withSuccess("""
                        {"id":"PAY-10","status":"approved","external_reference":"10","transaction_amount":40.00,"currency_id":"PEN"}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.PaymentResult result = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "card-token", "visa", 1), 50L, IDEMPOTENCY_KEY);

        assertEquals("APROBADO", result.estado());
        assertEquals("PAY-10", result.paymentId());
        assertEquals(new BigDecimal("40.00"), result.monto());
        assertEquals(EstadoCita.CONFIRMADA, appointment.getEstado());
        ArgumentCaptor<Pago> paid = ArgumentCaptor.forClass(Pago.class);
        verify(pagoRepo).save(paid.capture());
        assertEquals("MERCADOPAGO", paid.getValue().getMetodo());
        verify(citaRepo).save(appointment);
        ArgumentCaptor<PagoTransaccion> saved = ArgumentCaptor.forClass(PagoTransaccion.class);
        verify(txRepo).save(saved.capture());
        assertEquals("APROBADO", saved.getValue().getEstado());
        assertEquals("MERCADOPAGO_TARJETA", saved.getValue().getProveedor());
        assertEquals(new BigDecimal("40.00"), saved.getValue().getMonto());
        assertEquals(IDEMPOTENCY_KEY, saved.getValue().getIdempotencyKey());
        server.verify();
    }

    @Test
    void tarjetaReintentoDeLaMismaClaveReusaTransaccion_yNoVuelveALlamarAlProveedor() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        PagoTransaccion existing = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", "PAY-10",
                "PENDIENTE_WEBHOOK", new BigDecimal("40.00"), "enviado", IDEMPOTENCY_KEY);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(existing));

        MercadoPagoService.PaymentResult result = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "different-single-use-token", "visa", 1), 50L, IDEMPOTENCY_KEY);

        assertEquals("PAY-10", result.paymentId());
        assertEquals("PENDIENTE_WEBHOOK", result.estado());
        verify(txRepo, never()).save(any(PagoTransaccion.class));
    }

    @Test
    void tarjetaRechazadaConLaMismaClaveNoReintentaCobroEnElProveedor() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        PagoTransaccion rejected = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", null,
                "RECHAZADO", new BigDecimal("40.00"), "rejected", IDEMPOTENCY_KEY);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(rejected));

        MercadoPagoService.PaymentResult result = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "new-single-use-token", "visa", 1), 50L, IDEMPOTENCY_KEY);

        assertEquals("RECHAZADO", result.estado());
        assertEquals(new BigDecimal("40.00"), result.monto());
        verify(txRepo, never()).save(any(PagoTransaccion.class));
    }

    @Test
    void tarjetaRechazaTitularAjenoYClaveNoUuid() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1), 99L, IDEMPOTENCY_KEY));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
        ResponseStatusException badKey = assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1), 50L, "not-a-uuid"));
        assertEquals(HttpStatus.BAD_REQUEST, badKey.getStatusCode());
    }

    @Test
    void tarjetaValidaSolicitudConfiguracionCitaYTransaccionPendienteAntesDeEnviar() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        ResponseStatusException nullRequest = assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(null, 50L, IDEMPOTENCY_KEY));
        assertEquals(HttpStatus.BAD_REQUEST, nullRequest.getStatusCode());
        ResponseStatusException invalidAppointmentId = assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(0L, "token", "visa", 1), 50L,
                        IDEMPOTENCY_KEY));
        assertEquals(HttpStatus.BAD_REQUEST, invalidAppointmentId.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, " ", "visa", 1), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "bad method", 1), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 13), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());

        MercadoPagoService disabled = new MercadoPagoService("ACCESS_MOCK", "secret", false, "", "PUBLIC_KEY",
                new BigDecimal("40.00"), new BigDecimal("35.00"), Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
                () -> disabled.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());

        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());

        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of(
                new PagoTransaccion(appointment, "YAPE", null, "PENDIENTE_VERIFICACION",
                        new BigDecimal("40.00"), "pendiente")));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());

        PagoTransaccion walletKey = new PagoTransaccion(appointment, "YAPE", null,
                "PENDIENTE_VERIFICACION", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(walletKey));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1), 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());
    }

    @Test
    void tarjetaManejaRechazoTimeoutRespuestaIncompletaInconsistenteYEstadosPendientes() throws Exception {
        MercadoPagoService.PaymentResult rejected = submitCardWith(withStatus(HttpStatus.BAD_REQUEST));
        assertEquals("RECHAZADO", rejected.estado());
        assertEquals(null, rejected.paymentId());

        MercadoPagoService.PaymentResult timeout = submitCardWith(request -> { throw new IOException("timeout"); });
        assertEquals("PENDIENTE", timeout.estado());

        MercadoPagoService.PaymentResult emptyBody = submitCardWith(
                org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess());
        assertEquals("PENDIENTE", emptyBody.estado());
        MercadoPagoService.PaymentResult missingId = submitCardWith(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertEquals("PENDIENTE", missingId.estado());

        MercadoPagoService.PaymentResult mismatch = submitCardWith(withSuccess("""
                {"id":"PAY-MISMATCH","status":"approved","external_reference":"99","transaction_amount":40.00}
                """, MediaType.APPLICATION_JSON));
        assertEquals("OBSERVADO", mismatch.estado());

        MercadoPagoService.PaymentResult refused = submitCardWith(withSuccess("""
                {"id":"PAY-REJECTED","status":"rejected","external_reference":"10","transaction_amount":40.00}
                """, MediaType.APPLICATION_JSON));
        assertEquals("RECHAZADO", refused.estado());

        MercadoPagoService.PaymentResult cancelled = submitCardWith(withSuccess("""
                {"id":"PAY-CANCELLED","status":"cancelled","external_reference":"10","transaction_amount":40.00}
                """, MediaType.APPLICATION_JSON));
        assertEquals("RECHAZADO", cancelled.estado());

        MercadoPagoService.PaymentResult inProcess = submitCardWith(withSuccess("""
                {"id":"PAY-PENDING","status":"in_process","external_reference":"10","transaction_amount":40.00}
                """, MediaType.APPLICATION_JSON));
        assertEquals("PENDIENTE", inProcess.estado());
    }

    @Test
    void pasarelaInternaConfirmaLaCitaConTarjeta_sinGuardarDatosDeTarjeta() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(pagoRepo.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));

        MercadoPagoService.PaymentResult result = service.registrarPagoInterno(
                new PagoWalletRequest(10L, null, null), "tarjeta", 50L, IDEMPOTENCY_KEY);

        assertEquals("APROBADO", result.estado());
        assertEquals(EstadoCita.CONFIRMADA, appointment.getEstado());
        ArgumentCaptor<PagoTransaccion> saved = ArgumentCaptor.forClass(PagoTransaccion.class);
        verify(txRepo).saveAndFlush(saved.capture());
        assertEquals(MercadoPagoService.PROVEEDOR_INTERNO, saved.getValue().getProveedor());
        assertEquals("APROBADO", saved.getValue().getEstado());
        ArgumentCaptor<Pago> paid = ArgumentCaptor.forClass(Pago.class);
        verify(pagoRepo).save(paid.capture());
        assertEquals("TARJETA", paid.getValue().getMetodo());
    }

    @Test
    void pasarelaInternaExigeCelularYCodigoEnYape_yRechazaMediosDesconocidos() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoInterno(new PagoWalletRequest(10L, null, null), "YAPE", 50L,
                        IDEMPOTENCY_KEY)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoInterno(new PagoWalletRequest(10L, "987654321", "12345"), "YAPE", 50L,
                        IDEMPOTENCY_KEY)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoInterno(new PagoWalletRequest(10L, null, null), "EFECTIVO", 50L,
                        IDEMPOTENCY_KEY)).getStatusCode().value());
        verify(pagoRepo, never()).save(any(Pago.class));
    }

    @Test
    void pasarelaInternaConYapeGuardaSoloUltimosDigitos_yElReintentoNoDuplicaElPago() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(pagoRepo.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));

        service.registrarPagoInterno(new PagoWalletRequest(10L, "987654321", "123456"), "YAPE", 50L,
                IDEMPOTENCY_KEY);

        ArgumentCaptor<PagoTransaccion> saved = ArgumentCaptor.forClass(PagoTransaccion.class);
        verify(txRepo).saveAndFlush(saved.capture());
        assertTrue(saved.getValue().getDetalle().contains("4321"));
        assertFalse(saved.getValue().getDetalle().contains("123456"));

        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(saved.getValue()));
        MercadoPagoService.PaymentResult replay = service.registrarPagoInterno(
                new PagoWalletRequest(10L, "987654321", "123456"), "YAPE", 50L, IDEMPOTENCY_KEY);
        assertEquals("APROBADO", replay.estado());
        verify(pagoRepo, times(1)).save(any(Pago.class));
    }

    @Test
    void pasarelaInternaRechazaCitaAjenaOYaConfirmada() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoInterno(new PagoWalletRequest(10L, null, null), "TARJETA", 99L,
                        IDEMPOTENCY_KEY)).getStatusCode().value());
        ReflectionTestUtils.setField(appointment, "estado", EstadoCita.CONFIRMADA);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoInterno(new PagoWalletRequest(10L, null, null), "TARJETA", 50L,
                        IDEMPOTENCY_KEY)).getStatusCode().value());
        verify(pagoRepo, never()).save(any(Pago.class));
    }

    @Test
    void yapeGuardaSoloUltimosDigitos_yDejaLaCitaReservadaHastaCaja() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));

        MercadoPagoService.PaymentResult result = service.registrarPagoWallet(
                new PagoWalletRequest(10L, "987654321", "123456"), "YAPE", 50L, IDEMPOTENCY_KEY);

        assertEquals("PENDIENTE_VERIFICACION", result.estado());
        assertTrue(result.mensaje().contains("Recepción verificará"));
        assertEquals(EstadoCita.RESERVADA, appointment.getEstado());
        ArgumentCaptor<PagoTransaccion> saved = ArgumentCaptor.forClass(PagoTransaccion.class);
        verify(txRepo).saveAndFlush(saved.capture());
        assertEquals("YAPE", saved.getValue().getProveedor());
        assertTrue(saved.getValue().getDetalle().contains("4321"));
        assertFalse(saved.getValue().getDetalle().contains("123456"));
        verify(pagoRepo, never()).save(any(Pago.class));
    }

    @Test
    void walletReusaLaClaveCorrecta_yRechazaSolicitudInvalidaAjenaOConCitaPagada() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(null, "YAPE", 50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, null, null), "EFECTIVO", 50L,
                        IDEMPOTENCY_KEY)).getStatusCode());

        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        PagoTransaccion existing = new PagoTransaccion(appointment, "PLIN", null,
                "PENDIENTE_VERIFICACION", new BigDecimal("40.00"), "pending", IDEMPOTENCY_KEY);
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(existing));
        MercadoPagoService.PaymentResult replay = service.registrarPagoWallet(
                new PagoWalletRequest(10L, null, null), "plin", 50L, IDEMPOTENCY_KEY);
        assertEquals("PENDIENTE_VERIFICACION", replay.estado());
        verify(txRepo, never()).saveAndFlush(any(PagoTransaccion.class));

        Cita other = buildCita(11L, 51L);
        when(citaRepo.findByIdForUpdate(11L)).thenReturn(Optional.of(other));
        when(txRepo.findByIdempotencyKey("00000000-0000-4000-8000-000000000043"))
                .thenReturn(Optional.of(existing));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(11L, null, null), "PLIN", 51L,
                        "00000000-0000-4000-8000-000000000043")).getStatusCode());

        when(txRepo.findByIdempotencyKey("00000000-0000-4000-8000-000000000044"))
                .thenReturn(Optional.empty());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(11L, null, null), "PLIN", 99L,
                        "00000000-0000-4000-8000-000000000044")).getStatusCode());

        appointment.setEstado(EstadoCita.CANCELADA);
        when(txRepo.findByIdempotencyKey("00000000-0000-4000-8000-000000000045"))
                .thenReturn(Optional.empty());
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, null, null), "PLIN", 50L,
                        "00000000-0000-4000-8000-000000000045")).getStatusCode());
    }

    @Test
    void plinQuedaPendienteYYapeRechazaDatosInvalidos() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));

        MercadoPagoService.PaymentResult result = service.registrarPagoWallet(
                new PagoWalletRequest(10L, null, null), "PLIN", 50L, IDEMPOTENCY_KEY);
        assertEquals("PENDIENTE_VERIFICACION", result.estado());
        assertEquals(EstadoCita.RESERVADA, appointment.getEstado());
        verify(pagoRepo, never()).save(any(Pago.class));

        ResponseStatusException invalidYape = assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, "9876543210", "12345"),
                        "YAPE", 50L, "00000000-0000-4000-8000-000000000043"));
        assertEquals(HttpStatus.BAD_REQUEST, invalidYape.getStatusCode());
    }

    @Test
    void unPagoPendienteBloqueaOtroMetodo_yLaClaveNoSePuedeReutilizarEntreMetodos() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of(
                new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", null,
                        "PENDIENTE_WEBHOOK", new BigDecimal("40.00"), "pending", IDEMPOTENCY_KEY)));
        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, null, null), "PLIN", 50L,
                        "00000000-0000-4000-8000-000000000043"));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        PagoTransaccion existing = new PagoTransaccion(appointment, "YAPE", null,
                "PENDIENTE_VERIFICACION", new BigDecimal("40.00"), "pending", IDEMPOTENCY_KEY);
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(existing));
        ResponseStatusException wrongMethod = assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, null, null), "PLIN", 50L, IDEMPOTENCY_KEY));
        assertEquals(HttpStatus.CONFLICT, wrongMethod.getStatusCode());
    }

    private String signWebhook(String secret, String dataId, String requestId, String timestamp) throws Exception {
        String manifest = "id:" + dataId + ";request-id:" + requestId + ";ts:" + timestamp + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] raw = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte value : raw) hex.append(String.format("%02x", value));
        return "ts=" + timestamp + ",v1=" + hex;
    }

    @Test
    void firmaWebhookAceptaSoloHmacValidoDentroDe300Segundos() throws Exception {
        String secret = "local-webhook-test-secret";
        MercadoPagoService service = buildService("ACCESS_MOCK", secret);
        String dataId = "987654";
        String requestId = "req-id";
        long now = Instant.now().getEpochSecond();
        assertTrue(service.validarFirmaWebhook(signWebhook(secret, dataId, requestId, String.valueOf(now)), requestId, dataId));
        assertTrue(service.validarFirmaWebhook(signWebhook(secret, dataId, requestId, String.valueOf(now - 300)), requestId, dataId));
        assertFalse(service.validarFirmaWebhook("ts=1,v1=invalid", requestId, dataId));
        assertFalse(service.validarFirmaWebhook(signWebhook(secret, dataId, requestId, String.valueOf(now - 301)), requestId, dataId));
        assertFalse(service.validarFirmaWebhook(signWebhook(secret, dataId, requestId, String.valueOf(now + 301)), requestId, dataId));
        assertFalse(service.validarFirmaWebhook("v1=invalid", requestId, dataId));
        assertFalse(service.validarFirmaWebhook(signWebhook(secret, dataId, requestId, "not-a-number"), requestId, dataId));
        assertFalse(service.validarFirmaWebhook("ts=1,v1=invalid", null, dataId));
        assertFalse(service.validarFirmaWebhook("ts=1,v1=invalid", requestId, null));
    }

    @Test
    void firmaWebhookSinSecretoPermaneceCerrada_salvoExcepcionDeDesarrollo() {
        MercadoPagoService closed = buildService("ACCESS_MOCK", "");
        assertFalse(closed.validarFirmaWebhook(null, null, "123"));
        MercadoPagoService dev = new MercadoPagoService("ACCESS_MOCK", "", true,
                citaRepo, pagoRepo, txRepo);
        assertTrue(dev.validarFirmaWebhook(null, null, "123"));
    }

    @Test
    void webhookAprobadoConfirmaUnaSolaVez_soloConTransaccionTarjetaAsociada() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        Cita appointment = buildCita(10L, 50L);
        PagoTransaccion pending = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", null,
                "PENDIENTE_WEBHOOK", new BigDecimal("40.00"), "sent", IDEMPOTENCY_KEY);
        AtomicReference<PagoTransaccion> stored = new AtomicReference<>(pending);
        when(txRepo.findByExternalId("PAY-10")).thenAnswer(inv -> {
            PagoTransaccion current = stored.get();
            return current.getExternalId() == null ? Optional.empty() : Optional.of(current);
        });
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of(pending));
        when(txRepo.save(any(PagoTransaccion.class))).thenAnswer(inv -> {
            PagoTransaccion tx = inv.getArgument(0);
            stored.set(tx);
            return tx;
        });
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(pagoRepo.save(any(Pago.class))).thenAnswer(inv -> inv.getArgument(0));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-10"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":10,"status":"approved","external_reference":"10","transaction_amount":40.00,"currency_id":"PEN"}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.VerificacionResult result = service.verificarYRegistrarPago("PAY-10");

        assertEquals("APROBADO", result.estado());
        assertEquals(EstadoCita.CONFIRMADA, appointment.getEstado());
        assertNotNull(appointment.getPago());
        assertEquals("APROBADO", stored.get().getEstado());
        verify(pagoRepo).save(any(Pago.class));
        assertEquals("APROBADO", service.verificarYRegistrarPago("PAY-10").estado());
        server.verify();
    }

    @Test
    void webhook404EsControlado_yPagoWalletNotificadoSeIgnora() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/NO-PAY"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withStatus(HttpStatus.NOT_FOUND));
        assertEquals("NO_ENCONTRADO", service.verificarYRegistrarPago("NO-PAY").estado());
        server.verify();

        Cita appointment = buildCita(10L, 50L);
        when(txRepo.findByExternalId("PAY-WALLET")).thenReturn(Optional.of(new PagoTransaccion(
                appointment, "YAPE", "PAY-WALLET", "PENDIENTE_VERIFICACION", new BigDecimal("40.00"), "pending")));
        RestClient.Builder secondBuilder = RestClient.builder();
        MockRestServiceServer second = MockRestServiceServer.bindTo(secondBuilder).build();
        ReflectionTestUtils.setField(service, "restClient", secondBuilder.build());
        assertEquals("IGNORADO", service.verificarYRegistrarPago("PAY-WALLET").estado());
        verify(pagoRepo, never()).save(any(Pago.class));
        second.verify();
    }

    @Test
    void webhookObservaImporteInconsistente_yNoCreaPago() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        Cita appointment = buildCita(10L, 50L);
        PagoTransaccion pending = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", null,
                "PENDIENTE_WEBHOOK", new BigDecimal("40.00"), "sent", IDEMPOTENCY_KEY);
        when(txRepo.findByExternalId("PAY-WRONG-AMOUNT")).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of(pending));
        when(txRepo.save(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-WRONG-AMOUNT"))
                .andRespond(withSuccess("""
                        {"id":21,"status":"approved","external_reference":"10","transaction_amount":41.00,"currency_id":"PEN"}
                        """, MediaType.APPLICATION_JSON));

        assertEquals("OBSERVADO", service.verificarYRegistrarPago("PAY-WRONG-AMOUNT").estado());
        assertEquals(EstadoCita.RESERVADA, appointment.getEstado());
        verify(pagoRepo, never()).save(any(Pago.class));
        server.verify();
    }

    @Test
    void validarNotificationUrlRequiereDestinoHttpsExactoSinComponentesInseguros() {
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(null));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(" "));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl("not a url"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "http://sigesmed-policlinico.onrender.com/api/v1/pagos/mercadopago/webhook"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://sigesmed-policlinico.onrender.com/other"));
        assertEquals(NOTIFICATION_URL, MercadoPagoService.validarNotificationUrl(NOTIFICATION_URL));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://user@sigesmed-policlinico.onrender.com/api/v1/pagos/mercadopago/webhook"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://sigesmed-policlinico.onrender.com/api/v1/pagos/mercadopago/webhook?token=x"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://sigesmed-policlinico.onrender.com/api/v1/pagos/mercadopago/webhook#fragmento"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://sigesmed-policlinico.onrender.com/api/v1/pagos/mercadopago/webhook/extra"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://evil.example/api/v1/pagos/mercadopago/webhook"));
        assertEquals(NOTIFICATION_URL, MercadoPagoService.validarNotificationUrl(NOTIFICATION_URL));
    }

    @Test
    void validacionTarjetaCubreCamposNulosLimitesYClaveReutilizadaEnCitaPagada() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(null, "token", "visa", 1),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, null, "visa", 1),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "x".repeat(121), "visa", 1),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", null, 1),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 0),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1),
                        50L, "z".repeat(36))).getStatusCode());

        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        PagoTransaccion stored = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", null,
                "PENDIENTE", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(stored));
        appointment.confirmarConPago(new Pago("YAPE", new BigDecimal("40.00"),
                com.sigesmed.api.domain.enums.EstadoPago.PAGADO, appointment.getPaciente().getUsuario()));
        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
    }

    @Test
    void verificarPagoParaUsuarioValidaIdentificadorExistenciaYTitular() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario(null, 50L, "PACIENTE")).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("x".repeat(121), 50L, "PACIENTE")).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("MISSING", 50L, "PACIENTE")).getStatusCode());

        Cita appointment = buildCita(10L, 50L);
        PagoTransaccion stored = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", "PAY-USER",
                "PENDIENTE", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        when(txRepo.findByExternalId("PAY-USER")).thenReturn(Optional.of(stored));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("PAY-USER", 51L, "PACIENTE")).getStatusCode());
        assertEquals("PENDIENTE", service.verificarYRegistrarPagoParaUsuario("PAY-USER", 50L, "PACIENTE").estado());
        assertEquals("PENDIENTE", service.verificarYRegistrarPagoParaUsuario("PAY-USER", 51L, "RECEPCIONISTA").estado());
    }

    @Test
    void verificarPagoManejaConfiguracionAusenteTimeoutYRespuestaVacia() {
        MercadoPagoService disabled = new MercadoPagoService(null, null, false, null, null, null, null,
                null, citaRepo, pagoRepo, txRepo);
        assertEquals("PENDIENTE", disabled.verificarYRegistrarPago("PAY-NOT-CONFIGURED").estado());

        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-TIMEOUT"))
                .andRespond(request -> { throw new IOException("timeout"); });
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-EMPTY"))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess());
        assertEquals("PENDIENTE", service.verificarYRegistrarPago("PAY-TIMEOUT").estado());
        assertEquals("PENDIENTE", service.verificarYRegistrarPago("PAY-EMPTY").estado());
        assertEquals("PENDIENTE", service.verificarYRegistrarPago("").estado());
        assertEquals("IGNORADO", service.verificarYRegistrarPago("x".repeat(121)).estado());
        server.verify();
    }

    @Test
    void webhookIgnoraReferenciaAjenaCitaInexistenteOSolicitudNoRegistrada() {
        assertEquals("IGNORADO", respondToWebhook("PAY-NO-REFERENCE", 10L, null, null,
                "{\"external_reference\":\"abc\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\"}").estado());
        assertEquals("NO_ENCONTRADO", respondToWebhook("PAY-NO-APPOINTMENT", 999L, null, null,
                "{\"external_reference\":\"999\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\"}").estado());

        Cita appointment = buildCita(10L, 50L);
        assertEquals("IGNORADO", respondToWebhook("PAY-NO-REQUEST", 10L, appointment, null,
                "{\"external_reference\":\"10\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\"}").estado());

        PagoTransaccion belongsToAnotherAppointment = new PagoTransaccion(buildCita(11L, 50L),
                "MERCADOPAGO_TARJETA", "PAY-WRONG-CITA", "PENDIENTE", new BigDecimal("40.00"),
                "pendiente", IDEMPOTENCY_KEY);
        when(txRepo.findByExternalId("PAY-WRONG-CITA")).thenReturn(Optional.of(belongsToAnotherAppointment));
        assertEquals("IGNORADO", respondToWebhook("PAY-WRONG-CITA", 10L, appointment,
                belongsToAnotherAppointment,
                "{\"external_reference\":\"10\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\"}").estado());
    }

    @Test
    void webhookControlaMonedaEstadosRechazadosYPagosYaConfirmados() {
        Cita appointment = buildCita(10L, 50L);
        PagoTransaccion pending = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", null,
                "PENDIENTE_WEBHOOK", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        assertEquals("OBSERVADO", respondToWebhook("PAY-WRONG-CURRENCY", 10L, appointment, pending,
                "{\"external_reference\":\"10\",\"transaction_amount\":40.00,\"currency_id\":\"USD\",\"status\":\"approved\"}").estado());

        Cita rejectedAppointment = buildCita(12L, 52L);
        PagoTransaccion rejectedTransaction = new PagoTransaccion(rejectedAppointment, "MERCADOPAGO_TARJETA",
                null, "PENDIENTE", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        assertEquals("RECHAZADO", respondToWebhook("PAY-REJECTED", 12L, rejectedAppointment,
                rejectedTransaction,
                "{\"external_reference\":\"12\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\",\"status\":\"rejected\"}").estado());

        Cita inProcessAppointment = buildCita(13L, 53L);
        PagoTransaccion inProcessTransaction = new PagoTransaccion(inProcessAppointment, "MERCADOPAGO_TARJETA",
                null, "PENDIENTE", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        assertEquals("PENDIENTE", respondToWebhook("PAY-IN-PROCESS", 13L, inProcessAppointment,
                inProcessTransaction,
                "{\"external_reference\":\"13\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\",\"status\":\"in_process\"}").estado());

        Cita cancelledAppointment = buildCita(15L, 55L);
        PagoTransaccion cancelledTransaction = new PagoTransaccion(cancelledAppointment,
                "MERCADOPAGO_TARJETA", null, "PENDIENTE", new BigDecimal("40.00"), "pendiente",
                IDEMPOTENCY_KEY);
        assertEquals("RECHAZADO", respondToWebhook("PAY-CANCELLED", 15L, cancelledAppointment,
                cancelledTransaction,
                "{\"external_reference\":\"15\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\",\"status\":\"cancelled\"}").estado());

        Cita paidAppointment = buildCita(14L, 54L);
        paidAppointment.confirmarConPago(new Pago("EFECTIVO", new BigDecimal("40.00"),
                com.sigesmed.api.domain.enums.EstadoPago.PAGADO, paidAppointment.getPaciente().getUsuario()));
        PagoTransaccion duplicate = new PagoTransaccion(paidAppointment, "MERCADOPAGO_TARJETA", null,
                "PENDIENTE_WEBHOOK", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        assertEquals("OBSERVADO", respondToWebhook("PAY-ALREADY-PAID", 14L, paidAppointment, duplicate,
                "{\"external_reference\":\"14\",\"transaction_amount\":40.00,\"currency_id\":\"PEN\",\"status\":\"approved\"}").estado());
    }

    @Test
    void tarjetaUsaBusquedaAlternaYObservaImporteQueNoCoincide() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.empty());
        when(citaRepo.findById(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.empty());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(10L)).thenReturn(List.of());
        when(txRepo.saveAndFlush(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        when(txRepo.save(any(PagoTransaccion.class))).thenAnswer(inv -> inv.getArgument(0));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments"))
                .andRespond(withSuccess("{\"id\":\"PAY-WRONG-AMOUNT\",\"status\":\"approved\","
                        + "\"external_reference\":\"10\",\"transaction_amount\":41.00}",
                        MediaType.APPLICATION_JSON));

        MercadoPagoService.PaymentResult result = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "token", "visa", 1), 50L, IDEMPOTENCY_KEY);

        assertEquals("OBSERVADO", result.estado());
        assertEquals("PAY-WRONG-AMOUNT", result.paymentId());
        assertEquals(EstadoCita.RESERVADA, appointment.getEstado());
        server.verify();
    }

    @Test
    void tarjetaNoPermiteCitaConfirmadaAunqueLaTransaccionEstePendiente() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        ReflectionTestUtils.setField(appointment, "estado", EstadoCita.CONFIRMADA);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(new PagoTransaccion(
                appointment, "MERCADOPAGO_TARJETA", null, "PENDIENTE", new BigDecimal("40.00"),
                "pendiente", IDEMPOTENCY_KEY)));

        assertEquals(HttpStatus.CONFLICT, assertThrows(ResponseStatusException.class,
                () -> service.procesarPagoTarjeta(new PagoTarjetaRequest(10L, "token", "visa", 1),
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
    }

    @Test
    void configuracionPagoRechazaTitularAusenteYTarifasInvalidas() {
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(appointment));
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.configuracionPago(10L, null)).getStatusCode());

        ReflectionTestUtils.setField(appointment.getPaciente(), "usuario", null);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.configuracionPago(10L, 50L)).getStatusCode());

        Cita tariffAppointment = buildCita(11L, 51L);
        when(citaRepo.findById(11L)).thenReturn(Optional.of(tariffAppointment));
        MercadoPagoService zeroTariff = new MercadoPagoService("ACCESS_MOCK", "secret", false,
                NOTIFICATION_URL, "PUBLIC_KEY", BigDecimal.ZERO, new BigDecimal("35.00"), Clock.systemUTC(),
                citaRepo, pagoRepo, txRepo);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
                () -> zeroTariff.configuracionPago(11L, 51L)).getStatusCode());

        MercadoPagoService excessiveScale = new MercadoPagoService("ACCESS_MOCK", "secret", false,
                NOTIFICATION_URL, "PUBLIC_KEY", new BigDecimal("40.001"), new BigDecimal("35.00"),
                Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, assertThrows(ResponseStatusException.class,
                () -> excessiveScale.configuracionPago(11L, 51L)).getStatusCode());
    }

    @Test
    void webhookNoDuplicaUnaTransaccionPreviamenteAprobadaSinReferenciaExterna() {
        Cita appointment = buildCita(10L, 50L);
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        MockRestServiceServer server = attachMockServer(service);
        PagoTransaccion pending = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", "PAY-APPROVED-AGAIN", "PENDIENTE", new BigDecimal("40.00"), "pendiente", IDEMPOTENCY_KEY);
        PagoTransaccion alreadyApproved = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA",
                "PAY-APPROVED-AGAIN", "APROBADO", new BigDecimal("40.00"), "aprobado", IDEMPOTENCY_KEY);
        when(txRepo.findByExternalId("PAY-APPROVED-AGAIN")).thenReturn(Optional.of(pending), Optional.of(alreadyApproved));
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-APPROVED-AGAIN"))
                .andRespond(withSuccess("{\"external_reference\":\"10\",\"transaction_amount\":40.00,"
                        + "\"currency_id\":\"PEN\",\"status\":\"approved\"}", MediaType.APPLICATION_JSON));

        MercadoPagoService.VerificacionResult result = service.verificarYRegistrarPago("PAY-APPROVED-AGAIN");

        assertEquals("APROBADO", result.estado());
        assertEquals(EstadoCita.RESERVADA, appointment.getEstado());
        verify(pagoRepo, never()).save(any(Pago.class));
        server.verify();
    }

    @Test
    void replayExponeMensajesDeTarjetaAprobadaYObservadaYWalletEnRevision() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(appointment));
        PagoTransaccion approved = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", "PAY-APPROVED", "APROBADO", new BigDecimal("40.00"), "aprobado", IDEMPOTENCY_KEY);
        when(txRepo.findByIdempotencyKey(IDEMPOTENCY_KEY)).thenReturn(Optional.of(approved));
        MercadoPagoService.PaymentResult approvedReplay = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "token", "visa", 1), 50L, IDEMPOTENCY_KEY);
        assertEquals("Pago aprobado. La cita ya está confirmada.", approvedReplay.mensaje());

        String observedKey = "00000000-0000-4000-8000-000000000043";
        PagoTransaccion observed = new PagoTransaccion(appointment, "MERCADOPAGO_TARJETA", "PAY-OBSERVED", "OBSERVADO", new BigDecimal("40.00"), "revisión", observedKey);
        when(txRepo.findByIdempotencyKey(observedKey)).thenReturn(Optional.of(observed));
        MercadoPagoService.PaymentResult observedReplay = service.procesarPagoTarjeta(
                new PagoTarjetaRequest(10L, "token", "visa", 1), 50L, observedKey);
        assertEquals("El estado del pago requiere revisión de recepción.", observedReplay.mensaje());

        String walletKey = "00000000-0000-4000-8000-000000000044";
        PagoTransaccion wallet = new PagoTransaccion(appointment, "PLIN", null,
                "APROBADO", new BigDecimal("40.00"), "verificado", walletKey);
        when(txRepo.findByIdempotencyKey(walletKey)).thenReturn(Optional.of(wallet));
        MercadoPagoService.PaymentResult walletReplay = service.registrarPagoWallet(
                new PagoWalletRequest(10L, null, null), "plin", 50L, walletKey);
        assertEquals("El pago está en revisión de recepción.", walletReplay.mensaje());
    }

    @Test
    void walletRechazaCitasInvalidasYCubreCadaDatoObligatorioDeYape() {
        MercadoPagoService service = buildService("ACCESS_MOCK", "secret");
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(0L, null, null), "PLIN",
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, "987654321", "12345"), "YAPE",
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.registrarPagoWallet(new PagoWalletRequest(10L, "9876543210", "123456"), "YAPE",
                        50L, IDEMPOTENCY_KEY)).getStatusCode());
    }

    @Test
    void configuracionTarjetaSoloSeActivaConCredencialesPublicasYWebhookValidos() {
        Cita appointment = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(appointment));
        MercadoPagoService noPublicKey = new MercadoPagoService("ACCESS_MOCK", "secret", false,
                NOTIFICATION_URL, "", new BigDecimal("40.00"), new BigDecimal("35.00"), Clock.systemUTC(),
                citaRepo, pagoRepo, txRepo);
        assertFalse(noPublicKey.configuracionPago(10L, 50L).tarjetaDisponible());
        MercadoPagoService noNotification = new MercadoPagoService("ACCESS_MOCK", "secret", false,
                "", "PUBLIC_KEY", new BigDecimal("40.00"), new BigDecimal("35.00"), Clock.systemUTC(),
                citaRepo, pagoRepo, txRepo);
        assertFalse(noNotification.configuracionPago(10L, 50L).tarjetaDisponible());
        MercadoPagoService unsafeNotification = new MercadoPagoService("ACCESS_MOCK", "secret", false,
                "https://evil.example/api/v1/pagos/mercadopago/webhook", "PUBLIC_KEY", new BigDecimal("40.00"),
                new BigDecimal("35.00"), Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        assertFalse(unsafeNotification.configuracionPago(10L, 50L).tarjetaDisponible());
    }
}
