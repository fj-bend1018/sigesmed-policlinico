package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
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
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class MercadoPagoServiceTest {

    private CitaRepository citaRepo;
    private PagoRepository pagoRepo;
    private PagoTransaccionRepository txRepo;

    @BeforeEach
    void setUp() {
        citaRepo = mock(CitaRepository.class);
        pagoRepo = mock(PagoRepository.class);
        txRepo = mock(PagoTransaccionRepository.class);
    }

    private MercadoPagoService buildService(String token, String secret, String origin) {
        return new MercadoPagoService(token, secret, origin, citaRepo, pagoRepo, txRepo);
    }

    private MockRestServiceServer attachMockServer(MercadoPagoService service) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        return server;
    }

    private Cita buildCita(Long citaId, Long patientUserId) {
        Usuario u = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(u, "id", patientUserId);
        Paciente p = new Paciente(u, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Especialidad esp = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen", "CMP-001", Set.of(esp));
        Horario h = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));
        Cita c = new Cita(p, h, esp, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(c, "id", citaId);
        return c;
    }

    @Test
    void crearPreferencia_sinCredencial_dejaPendienteYNoLlamaHttp() {
        MercadoPagoService service = buildService("", "", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);
        Cita c = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(c));

        MercadoPagoService.PreferenciaResult res = service.crearPreferenciaParaUsuario(10L, new BigDecimal("45.00"), 50L);

        assertFalse(res.configurado());
        assertEquals("", res.preferenceId());
        assertTrue(res.mensaje().contains("SIGESMED_MP_ACCESS_TOKEN"));
        ArgumentCaptor<PagoTransaccion> cap = ArgumentCaptor.forClass(PagoTransaccion.class);
        verify(txRepo).save(cap.capture());
        assertEquals("PENDIENTE", cap.getValue().getEstado());
        assertEquals(new BigDecimal("45.00"), cap.getValue().getMonto());
        server.verify();
    }

    @Test
    void crearPreferencia_titularAjeno403YCitaInexistente404() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "", "http://localhost:4200");
        Cita c = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(c));
        when(citaRepo.findById(999L)).thenReturn(Optional.empty());

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> service.crearPreferenciaParaUsuario(10L, new BigDecimal("40.00"), 99L));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        ResponseStatusException notFound = assertThrows(ResponseStatusException.class,
                () -> service.crearPreferenciaParaUsuario(999L, new BigDecimal("40.00"), 50L));
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
    }

    @Test
    void crearPreferencia_conMockExitoso_retornaCheckoutYGuardaPendiente() {
        MercadoPagoService service = new MercadoPagoService(
                "TOKEN_MOCK", "", false, "https://sigesmed.pe",
                "https://sigesmed.pe", "sigesmed.pe,localhost",
                Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        MockRestServiceServer server = attachMockServer(service);
        Cita c = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(c));

        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer TOKEN_MOCK"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"auto_return\":\"approved\"")))
                .andRespond(withSuccess("""
                        {"id":"PREF-123","init_point":"https://mp/init/123","sandbox_init_point":"https://mp/sbx/123"}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.PreferenciaResult res = service.crearPreferenciaParaUsuario(10L, null, 50L);

        assertTrue(res.configurado());
        assertEquals("PREF-123", res.preferenceId());
        assertEquals("https://mp/init/123", res.initPoint());
        assertEquals("https://mp/sbx/123", res.sandboxInitPoint());
        ArgumentCaptor<PagoTransaccion> cap = ArgumentCaptor.forClass(PagoTransaccion.class);
        verify(txRepo).save(cap.capture());
        assertEquals("PREF-123", cap.getValue().getPreferenceId());
        assertEquals("PENDIENTE", cap.getValue().getEstado());
        assertEquals(new BigDecimal("40.00"), cap.getValue().getMonto());
        server.verify();
    }

    @Test
    void crearPreferencia_incluyeNotificationUrlPublicaEnLaPreferencia() {
        String notificationUrl = "https://api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook";
        MercadoPagoService service = new MercadoPagoService(
                "TOKEN_MOCK", "", false, "https://sigesmed.onrender.com",
                "https://sigesmed.onrender.com", "sigesmed.onrender.com", notificationUrl,
                Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        MockRestServiceServer server = attachMockServer(service);
        Cita c = buildCita(11L, 50L);
        when(citaRepo.findById(11L)).thenReturn(Optional.of(c));

        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "\"notification_url\":\"" + notificationUrl + "\"")))
                .andRespond(withSuccess("{\"id\":\"PREF-NOTICE\",\"init_point\":\"https://mp/init\",\"sandbox_init_point\":\"https://mp/sbx\"}",
                        MediaType.APPLICATION_JSON));

        MercadoPagoService.PreferenciaResult result = service.crearPreferenciaParaUsuario(11L, null, 50L);

        assertTrue(result.configurado());
        assertEquals("PREF-NOTICE", result.preferenceId());
        server.verify();
    }

    @Test
    void crearPreferencia_errorProveedorHaceFallbackPendiente() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);
        Cita c = buildCita(10L, 50L);
        when(citaRepo.findById(10L)).thenReturn(Optional.of(c));

        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andRespond(withServerError());

        MercadoPagoService.PreferenciaResult res = service.crearPreferenciaParaUsuario(10L, new BigDecimal("50.00"), 50L);

        assertFalse(res.configurado());
        verify(txRepo).save(any(PagoTransaccion.class));
        server.verify();
    }

    private String signWebhook(String secret, String dataId, String requestId, String ts) throws Exception {
        String manifest = "id:" + dataId + ";request-id:" + requestId + ";ts:" + ts + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] raw = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : raw) hex.append(String.format("%02x", b));
        return "ts=" + ts + ",v1=" + hex;
    }

    @Test
    void validarFirmaWebhook_validaHmacCorrectamenteYRechazaAlteradas() throws Exception {
        String secret = "mi-secreto-webhook-test";
        MercadoPagoService service = buildService("TOKEN_MOCK", secret, "http://localhost:4200");

        String dataId = "987654";
        String requestId = "req-abc-123";
        String ts = String.valueOf(Instant.now().getEpochSecond());
        String sig = signWebhook(secret, dataId, requestId, ts);

        assertTrue(service.validarFirmaWebhook(sig, requestId, dataId));
        assertFalse(service.validarFirmaWebhook("ts=" + ts + ",v1=0000deadbeef", requestId, dataId));
        assertFalse(service.validarFirmaWebhook(null, requestId, dataId));
        assertFalse(service.validarFirmaWebhook("ts=" + ts, requestId, dataId));
    }

    @Test
    void validarFirmaWebhook_validaDesfaseTimestamp300sYFormatoNumerico() throws Exception {
        String secret = "mi-secreto-webhook-test";
        Instant fixedNow = Instant.parse("2026-12-04T20:00:00Z");
        Clock fixedClock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        MercadoPagoService service = new MercadoPagoService(
                "TOKEN_MOCK", secret, false, "http://localhost:4200",
                "http://localhost:4200", "localhost,127.0.0.1",
                fixedClock, citaRepo, pagoRepo, txRepo);

        long nowSec = fixedNow.getEpochSecond();
        String dataId = "PAY-TS-1";
        String reqId = "req-ts-1";

        // 1. ts actual -> válido
        assertTrue(service.validarFirmaWebhook(signWebhook(secret, dataId, reqId, String.valueOf(nowSec)), reqId, dataId));
        // Límite exacto +/- 300s -> válido
        assertTrue(service.validarFirmaWebhook(signWebhook(secret, dataId, reqId, String.valueOf(nowSec - 300)), reqId, dataId));
        // 2. ts de hace 10 min (600s) con firma HMAC válida -> rechazado (false)
        assertFalse(service.validarFirmaWebhook(signWebhook(secret, dataId, reqId, String.valueOf(nowSec - 600)), reqId, dataId));
        // 3. ts futuro (600s adelante) con firma HMAC válida -> rechazado (false)
        assertFalse(service.validarFirmaWebhook(signWebhook(secret, dataId, reqId, String.valueOf(nowSec + 600)), reqId, dataId));
        // 4. ts ausente -> rechazado
        assertFalse(service.validarFirmaWebhook("v1=abcdef1234", reqId, dataId));
        // 5. ts no numérico -> rechazado
        assertFalse(service.validarFirmaWebhook(signWebhook(secret, dataId, reqId, "no-numerico"), reqId, dataId));
    }

    @Test
    void returnUrl_soloPermiteHostsAutorizados_yUsaConfiguracionFija() {
        MercadoPagoService hostAjeno = new MercadoPagoService(
                "TOKEN_MOCK", "", false, "http://localhost:4200",
                "https://evil.attacker.com", "localhost,127.0.0.1",
                Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        Cita c = buildCita(90L, 50L);
        when(citaRepo.findByIdForUpdate(90L)).thenReturn(Optional.of(c));
        assertThrows(IllegalArgumentException.class,
                () -> hostAjeno.crearPreferenciaParaUsuario(90L, new BigDecimal("40.00"), 50L));

        MercadoPagoService hostPermitido = new MercadoPagoService(
                "TOKEN_MOCK", "", false, "http://localhost:4200",
                "http://localhost:4200", "localhost,127.0.0.1",
                Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        MockRestServiceServer server = attachMockServer(hostPermitido);
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(90L)).thenReturn(List.of());
        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("\"success\":\"http://localhost:4200/citas/90/pago?mp=success\"")))
                .andRespond(withSuccess("{\"id\":\"PREF-RET\",\"init_point\":\"https://mp/i\",\"sandbox_init_point\":\"https://mp/s\"}", MediaType.APPLICATION_JSON));

        MercadoPagoService.PreferenciaResult res = hostPermitido.crearPreferenciaParaUsuario(90L, new BigDecimal("40.00"), 50L);
        assertTrue(res.configurado());
        assertEquals("PREF-RET", res.preferenceId());
        server.verify();
    }

    @Test
    void notificationUrl_soloAdmiteElWebhookHttpsDeSigesmed() {
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(null));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(" "));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl("no-es-url"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "http://api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https:///api/v1/pagos/mercadopago/webhook"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://usuario@api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook#fragmento"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook?extra=1"));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarNotificationUrl(
                "https://api-sigesmed.onrender.com/otro-endpoint"));
        assertEquals("https://api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook",
                MercadoPagoService.validarNotificationUrl(
                        "https://api-sigesmed.onrender.com/api/v1/pagos/mercadopago/webhook"));
    }

    @Test
    void validarFirmaWebhook_sinSecretoYSinFlagDevuelveFalse() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "", "http://localhost:4200");
        assertFalse(service.validarFirmaWebhook(null, null, "123"));
        assertFalse(service.validarFirmaWebhook("ts=1,v1=abc", "req-1", "123"));
    }

    @Test
    void validarFirmaWebhook_sinSecretoConFlagDevTruePermiteEnLocal() {
        MercadoPagoService service = new MercadoPagoService(
                "TOKEN_MOCK", "", true, "http://localhost:4200", citaRepo, pagoRepo, txRepo);
        assertTrue(service.validarFirmaWebhook(null, null, "123"));
    }

    @Test
    void verificarYRegistrarPagoParaUsuario_pacienteAjenoDevuelve403() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);
        Cita citaTitular = buildCita(30L, 50L);

        // 1. Transacción ya registrada en BD perteneciente al usuario 50: paciente 99 debe recibir 403
        PagoTransaccion tx = new PagoTransaccion(citaTitular, "MERCADOPAGO_SANDBOX", "PAY-OWN-1", null,
                "APROBADO", new BigDecimal("40.00"), "ok");
        when(txRepo.findByExternalId("PAY-OWN-1")).thenReturn(Optional.of(tx));
        ResponseStatusException ex1 = assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("PAY-OWN-1", 99L, "PACIENTE"));
        assertEquals(HttpStatus.FORBIDDEN, ex1.getStatusCode());

        // 2. Transacción aún no registrada en BD, consultada a MP pero pertenece a cita de usuario 50 -> 403 sin guardar
        when(txRepo.findByExternalId("PAY-OWN-2")).thenReturn(Optional.empty());
        when(citaRepo.findById(30L)).thenReturn(Optional.of(citaTitular));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-OWN-2"))
                .andRespond(withSuccess("{\"status\":\"approved\",\"external_reference\":\"30\",\"transaction_amount\":40.00}",
                        MediaType.APPLICATION_JSON));

        ResponseStatusException ex2 = assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("PAY-OWN-2", 99L, "PACIENTE"));
        assertEquals(HttpStatus.FORBIDDEN, ex2.getStatusCode());
        verify(txRepo, never()).save(any());
        server.verify();
    }

    @Test
    void verificarYRegistrarPago_aprobadoConfirmaCita_yRepetidoEsIdempotente() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "sec", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);
        Cita c = buildCita(25L, 50L);

        when(txRepo.findByExternalId("PAY-777")).thenReturn(Optional.empty());
        when(citaRepo.findById(25L)).thenReturn(Optional.of(c));
        when(pagoRepo.save(any(Pago.class))).thenAnswer(inv -> {
            Pago pago = inv.getArgument(0);
            ReflectionTestUtils.setField(pago, "id", 8L);
            return pago;
        });

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-777"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer TOKEN_MOCK"))
                .andRespond(withSuccess("""
                        {"status":"approved","external_reference":"25","transaction_amount":60.00}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.VerificacionResult res = service.verificarYRegistrarPago("PAY-777");

        assertEquals("APROBADO", res.estado());
        assertEquals(25L, res.citaId());
        assertEquals(EstadoCita.CONFIRMADA, c.getEstado());
        assertNotNull(c.getPago());
        verify(txRepo).save(any(PagoTransaccion.class));
        verify(pagoRepo).save(any(Pago.class));
        server.verify();

        // Segundo llamado (webhook repetido): no duplica la transacción ni vuelve a llamar HTTP
        PagoTransaccion existente = new PagoTransaccion(c, "MERCADOPAGO_SANDBOX", "PAY-777", null,
                "APROBADO", new BigDecimal("60.00"), "Estado MP: approved");
        when(txRepo.findByExternalId("PAY-777")).thenReturn(Optional.of(existente));

        MercadoPagoService.VerificacionResult dup = service.verificarYRegistrarPago("PAY-777");
        assertEquals("APROBADO", dup.estado());
        assertEquals(25L, dup.citaId());
        verify(txRepo, org.mockito.Mockito.times(1)).save(any(PagoTransaccion.class));
    }

    @Test
    void verificarYRegistrarPago_sinCredencialYRechazado() {
        MercadoPagoService noCred = buildService("", "", "http://localhost:4200");
        assertEquals("PENDIENTE", noCred.verificarYRegistrarPago("PAY-1").estado());

        MercadoPagoService service = buildService("TOKEN_MOCK", "", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);
        Cita c = buildCita(26L, 50L);
        when(txRepo.findByExternalId("PAY-888")).thenReturn(Optional.empty());
        when(citaRepo.findById(26L)).thenReturn(Optional.of(c));

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-888"))
                .andRespond(withSuccess("""
                        {"status":"rejected","external_reference":"26","transaction_amount":40.00}
                        """, MediaType.APPLICATION_JSON));

        MercadoPagoService.VerificacionResult rejected = service.verificarYRegistrarPago("PAY-888");
        assertEquals("RECHAZADO", rejected.estado());
        assertEquals(EstadoCita.RESERVADA, c.getEstado());
        verify(pagoRepo, never()).save(any());
        server.verify();
    }

    @Test
    void crearPreferencia_estadosConflictivosCacheYServicioComplementario() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);

        // Cita ya confirmada -> 409
        Cita confirmada = buildCita(31L, 50L);
        confirmada.setEstado(EstadoCita.CONFIRMADA);
        when(citaRepo.findById(31L)).thenReturn(Optional.of(confirmada));
        ResponseStatusException c409 = assertThrows(ResponseStatusException.class,
                () -> service.crearPreferencia(31L, new BigDecimal("40.00")));
        assertEquals(HttpStatus.CONFLICT, c409.getStatusCode());

        // Cita inexistente en método directo -> IllegalArgumentException
        when(citaRepo.findById(998L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.crearPreferencia(998L, BigDecimal.TEN));

        // Cita con transacción previa APROBADO -> 409
        Cita conAprobada = buildCita(32L, 50L);
        when(citaRepo.findById(32L)).thenReturn(Optional.of(conAprobada));
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(32L)).thenReturn(List.of(
                new PagoTransaccion(conAprobada, "MERCADOPAGO_SANDBOX", "P1", "PREF-OK", "APROBADO", BigDecimal.TEN, "ok")));
        assertThrows(ResponseStatusException.class,
                () -> service.crearPreferenciaParaUsuario(32L, BigDecimal.ZERO, 50L));

        // Pendiente con preferenceId ya guardado (sin cache en memoria) -> reutiliza sin HTTP
        Cita conPendiente = buildCita(33L, 50L);
        when(citaRepo.findById(33L)).thenReturn(Optional.of(conPendiente));
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(33L)).thenReturn(List.of(
                new PagoTransaccion(conPendiente, "MERCADOPAGO_SANDBOX", null, "PREF-EXISTE", "PENDIENTE", BigDecimal.TEN, "pend")));
        MercadoPagoService.PreferenciaResult reused = service.crearPreferenciaParaUsuario(33L, BigDecimal.TEN, 50L);
        assertEquals("PREF-EXISTE", reused.preferenceId());

        // Servicio complementario + creación seguida de segunda llamada usando caché en memoria
        Usuario pu = new Usuario("70000009", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(pu, "id", 55L);
        Paciente p = new Paciente(pu, "Luis", "Paz", null, "70000009", LocalDate.of(1990, 1, 1), "l@test.pe");
        com.sigesmed.api.domain.entity.ServicioComplementario srv = new com.sigesmed.api.domain.entity.ServicioComplementario("Laboratorio");
        Horario hs = new Horario(srv, LocalDate.of(2026, 12, 20), LocalTime.of(11, 0));
        Cita cSrv = new Cita(p, hs, srv, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cSrv, "id", 34L);
        when(citaRepo.findById(34L)).thenReturn(Optional.of(cSrv));
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(34L)).thenReturn(List.of());
        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andRespond(withSuccess("{\"id\":\"PREF-SRV\",\"init_point\":\"https://mp/i\",\"sandbox_init_point\":\"https://mp/s\"}", MediaType.APPLICATION_JSON));
        MercadoPagoService.PreferenciaResult first = service.crearPreferencia(34L, null);
        assertEquals("PREF-SRV", first.preferenceId());
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(34L)).thenReturn(List.of(
                new PagoTransaccion(cSrv, "MERCADOPAGO_SANDBOX", null, "PREF-SRV", "PENDIENTE", new BigDecimal("40.00"), "ok")));
        MercadoPagoService.PreferenciaResult fromCache = service.crearPreferencia(34L, BigDecimal.TEN);
        assertEquals("https://mp/s", fromCache.sandboxInitPoint());
        server.verify();
    }

    @Test
    void verificarYRegistrarPagoParaUsuario_casosBordeValidacionYNotFound() {
        MercadoPagoService service = buildService("TOKEN_MOCK", "sec", "http://localhost:4200");
        MockRestServiceServer server = attachMockServer(service);

        assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario(" ", 1L, "PACIENTE"));
        assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("x".repeat(121), 1L, "PACIENTE"));

        // Cancelled y sin cita para sistema vs paciente 404
        when(txRepo.findByExternalId("PAY-CANCEL")).thenReturn(Optional.empty());
        when(txRepo.findByExternalId("PAY-NOCITA")).thenReturn(Optional.empty());
        when(citaRepo.findById(404L)).thenReturn(Optional.empty());
        when(txRepo.findByExternalId("PAY-SYS-NONE")).thenReturn(Optional.empty());

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-CANCEL"))
                .andRespond(withSuccess("{\"status\":\"cancelled\",\"external_reference\":\"invalid\",\"transaction_amount\":10.00}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-NOCITA"))
                .andRespond(withSuccess("{\"status\":\"in_process\",\"external_reference\":\"404\",\"transaction_amount\":10.00}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-SYS-NONE"))
                .andRespond(withSuccess("{\"status\":\"in_process\",\"external_reference\":\"404\",\"transaction_amount\":10.00}", MediaType.APPLICATION_JSON));

        assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("PAY-CANCEL", 1L, "PACIENTE"));
        assertThrows(ResponseStatusException.class,
                () -> service.verificarYRegistrarPagoParaUsuario("PAY-NOCITA", 1L, "PACIENTE"));
        MercadoPagoService.VerificacionResult sysRes = service.verificarYRegistrarPago("PAY-SYS-NONE");
        assertEquals("PENDIENTE", sysRes.estado());
        server.verify();

        // Constructor null, sin especialidad/servicio, pendiente sin prefId, firma sin xRequestId/dataId/v1
        MercadoPagoService nullCtor = new MercadoPagoService(null, null, false, null, citaRepo, pagoRepo, txRepo);
        assertFalse(nullCtor.isConfigurado());

        Cita sinEspNiSrv = buildCita(35L, 50L);
        ReflectionTestUtils.setField(sinEspNiSrv, "especialidad", null);
        when(citaRepo.findById(35L)).thenReturn(Optional.of(sinEspNiSrv));
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(35L)).thenReturn(List.of(
                new PagoTransaccion(sinEspNiSrv, "MERCADOPAGO_SANDBOX", null, " ", "PENDIENTE", BigDecimal.TEN, "p")));
        // sin token pero con pendiente existente -> no vuelve a guardar
        assertFalse(nullCtor.crearPreferencia(35L, BigDecimal.TEN).configurado());

        // Con token y pendiente con preferenceId vacío -> crea nueva preferencia
        when(citaRepo.findById(36L)).thenReturn(Optional.of(sinEspNiSrv));
        ReflectionTestUtils.setField(sinEspNiSrv, "id", 36L);
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(36L)).thenReturn(List.of(
                new PagoTransaccion(sinEspNiSrv, "MERCADOPAGO_SANDBOX", null, null, "PENDIENTE", BigDecimal.TEN, "p")));
        MockRestServiceServer s3 = attachMockServer(service);
        s3.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andRespond(withSuccess("{\"id\":\"\",\"init_point\":\"\",\"sandbox_init_point\":\"\"}", MediaType.APPLICATION_JSON));
        assertTrue(service.crearPreferencia(36L, BigDecimal.TEN).configurado());
        s3.verify();

        assertFalse(service.validarFirmaWebhook("ts=1,v1=a", null, "123"));
        assertFalse(service.validarFirmaWebhook("ts=1,v1=a", "req", null));
        assertFalse(service.validarFirmaWebhook("sinigual,ts=1,v1= ", "req", "123"));
        assertFalse(service.validarFirmaWebhook("ts=999999999999999999999999,v1=abc", "req", "123"));
    }

    @Test
    void validarReturnUrlBase_yCaminosBordePago_cubrenTodasLasRamas() {
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase(null, Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("   ", Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("http://bad host", Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("ftp://localhost:4200", Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("http://usr@localhost:4200", Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("http://localhost:4200#sec", Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("http:///path", Set.of("localhost")));
        assertThrows(IllegalArgumentException.class, () -> MercadoPagoService.validarReturnUrlBase("http://localhost:4200", null));
        assertEquals("http://localhost:4200", MercadoPagoService.validarReturnUrlBase("http://localhost:4200/", Set.of("localhost")));

        // allowedReturnHostsRaw nulo/vacío + respuesta null de RestClient al crear preferencia
        MercadoPagoService service = new MercadoPagoService(
                "TOKEN_MOCK", "sec", false, null,
                "http://localhost:4200/", "", Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        Cita c = buildCita(70L, 50L);
        when(citaRepo.findByIdForUpdate(70L)).thenReturn(Optional.of(c));
        assertThrows(IllegalArgumentException.class, () -> service.crearPreferenciaParaUsuario(70L, BigDecimal.TEN, 50L));

        MercadoPagoService okSvc = new MercadoPagoService(
                "TOKEN_MOCK", "sec", false, "http://localhost:4200",
                "http://localhost:4200", "localhost", Clock.systemUTC(), citaRepo, pagoRepo, txRepo);
        MockRestServiceServer server = attachMockServer(okSvc);
        when(txRepo.findByCita_IdOrderByCreadoEnDesc(70L)).thenReturn(List.of());
        server.expect(requestTo("https://api.mercadopago.com/checkout/preferences"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        MercadoPagoService.PreferenciaResult emptyPref = okSvc.crearPreferencia(70L, BigDecimal.TEN);
        assertEquals("", emptyPref.preferenceId());
        server.verify();
        server = attachMockServer(okSvc);

        // verificarYRegistrarPagoParaUsuario: PACIENTE con usuarioId null -> 403, STAFF con external_reference no numérico, y pay == null
        PagoTransaccion tx = new PagoTransaccion(c, "MERCADOPAGO_SANDBOX", "PAY-EX", null, "APROBADO", BigDecimal.TEN, "ok");
        when(txRepo.findByExternalId("PAY-EX")).thenReturn(Optional.of(tx));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> okSvc.verificarYRegistrarPagoParaUsuario("PAY-EX", null, "PACIENTE")).getStatusCode());

        when(txRepo.findByExternalId("PAY-STAFF-NOREF")).thenReturn(Optional.empty());
        when(txRepo.findByExternalId("PAY-NULL")).thenReturn(Optional.empty());
        Cita yaPagada = buildCita(71L, 50L);
        Pago pagoPrev = new Pago("MERCADOPAGO", BigDecimal.TEN, com.sigesmed.api.domain.enums.EstadoPago.PAGADO, yaPagada.getPaciente().getUsuario());
        yaPagada.confirmarConPago(pagoPrev);
        when(citaRepo.findByIdForUpdate(71L)).thenReturn(Optional.of(yaPagada));
        when(txRepo.findByExternalId("PAY-ALREADY")).thenReturn(Optional.empty());

        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-STAFF-NOREF"))
                .andRespond(withSuccess("{\"status\":\"approved\",\"external_reference\":\"bad\",\"transaction_amount\":10.00}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-NULL"))
                .andRespond(withSuccess("", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.mercadopago.com/v1/payments/PAY-ALREADY"))
                .andRespond(withSuccess("{\"status\":\"approved\",\"external_reference\":\"71\",\"transaction_amount\":10.00}", MediaType.APPLICATION_JSON));

        assertEquals("APROBADO", okSvc.verificarYRegistrarPagoParaUsuario("PAY-STAFF-NOREF", 9L, "RECEPCIONISTA").estado());
        assertEquals("PENDIENTE", okSvc.verificarYRegistrarPagoParaUsuario("PAY-NULL", 50L, "PACIENTE").estado());
        assertEquals("APROBADO", okSvc.verificarYRegistrarPagoParaUsuario("PAY-ALREADY", 9L, "ADMINISTRADOR").estado());
        verify(pagoRepo, never()).save(any());

        assertEquals("PENDIENTE", okSvc.verificarYRegistrarPago(null).estado());
        assertEquals("PENDIENTE", okSvc.verificarYRegistrarPago("  ").estado());
        server.verify();
    }
}
