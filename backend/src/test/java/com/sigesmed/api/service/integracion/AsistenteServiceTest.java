package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.util.List;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.ServicioComplementario;
import com.sigesmed.api.repository.EspecialidadRepository;
import com.sigesmed.api.repository.ServicioComplementarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class AsistenteServiceTest {

    private EspecialidadRepository espRepo;
    private ServicioComplementarioRepository srvRepo;

    @BeforeEach
    void setUp() {
        espRepo = mock(EspecialidadRepository.class);
        srvRepo = mock(ServicioComplementarioRepository.class);
        when(espRepo.findAll()).thenReturn(List.of(new Especialidad("Pediatría general")));
        when(srvRepo.findAll()).thenReturn(List.of(new ServicioComplementario("Laboratorio clínico")));
    }

    private MockRestServiceServer attachMockServer(AsistenteService service) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        return server;
    }

    @Test
    void consultar_geminiConClaveAizaRetornaRespuestaIA() {
        AsistenteService service = new AsistenteService("AIzaMockKeyValue123456", espRepo, srvRepo);
        MockRestServiceServer server = attachMockServer(service);

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=AIzaMockKeyValue123456"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"Atendemos de lunes a sábado de 8 a.m. a 8 p.m."}]}}]}
                        """, MediaType.APPLICATION_JSON));

        AsistenteService.AsistenteResponse res = service.consultar("¿Cuál es el horario?");

        assertTrue(res.geminiActivo());
        assertEquals("Gemini Flash · SIGESMED", res.fuente());
        assertTrue(res.respuesta().contains("lunes a sábado"));
        server.verify();
    }

    @Test
    void consultar_sinClaveUsaFaqLocalSegunTema() {
        AsistenteService service = new AsistenteService("", espRepo, srvRepo);
        assertFalse(service.isConfigurado());

        assertEquals("FAQ SIGESMED", service.consultar("").fuente());
        assertTrue(service.consultar("¿Cómo reprogramo mi cita?").respuesta().contains("2 horas antes"));
        assertTrue(service.consultar("¿Cuál es la ubicación?").respuesta().contains("Alfonso Ugarte"));
        assertTrue(service.consultar("¿Qué especialidades atienden?").respuesta().contains("Pediatría general"));
        assertTrue(service.consultar("¿Aceptan Mercado Pago?").respuesta().contains("ventanilla"));
        assertTrue(service.consultar("hola").respuesta().contains("351-6775"));
    }

    @Test
    void consultar_siGeminiFallaCaeALocalFaqSinError() {
        AsistenteService service = new AsistenteService("AQ.MockVertexKey", espRepo, srvRepo);
        MockRestServiceServer server = attachMockServer(service);

        server.expect(requestTo("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent?key=AQ.MockVertexKey"))
                .andRespond(withServerError());
        server.expect(requestTo("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.0-flash:generateContent?key=AQ.MockVertexKey"))
                .andRespond(withServerError());
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=AQ.MockVertexKey"))
                .andRespond(withServerError());
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=AQ.MockVertexKey"))
                .andRespond(withServerError());

        AsistenteService.AsistenteResponse res = service.consultar("¿Cuál es la dirección?");

        assertFalse(res.geminiActivo());
        assertEquals("FAQ SIGESMED", res.fuente());
        assertTrue(res.respuesta().contains("San Gregorio"));
        server.verify();
    }

    @Test
    void consultar_geminiSinTextoYNulosYCatalogoVacio() {
        when(espRepo.findAll()).thenReturn(List.of());
        when(srvRepo.findAll()).thenReturn(List.of());

        AsistenteService service = new AsistenteService(null, espRepo, srvRepo);
        assertEquals("FAQ SIGESMED", service.consultar(null).fuente());
        assertTrue(service.consultar("quiero llegar").respuesta().contains("Alfonso Ugarte"));
        assertTrue(service.consultar("qué serv ofrecen").respuesta().contains("Pediatría general"));
        assertTrue(service.consultar("cancelar cita").respuesta().contains("2 horas"));

        AsistenteService geminiEmpty = new AsistenteService("AIzaEmptyBody123", espRepo, srvRepo);
        MockRestServiceServer server = attachMockServer(geminiEmpty);
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=AIzaEmptyBody123"))
                .andRespond(withSuccess("{\"candidates\":[]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=AIzaEmptyBody123"))
                .andRespond(withSuccess("{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"   \"}]}}]}", MediaType.APPLICATION_JSON));

        AsistenteService.AsistenteResponse res = geminiEmpty.consultar("horario");
        assertFalse(res.geminiActivo());
        assertEquals("FAQ SIGESMED", res.fuente());
        server.verify();
    }

    @Test
    void consultar_respaldoFaqAnte429_5xx_yTimeout_sinRegistrarClaveEnLogs() {
        String fakeSecret = "FAKE-GEMINI-SECRET-98765";
        Logger svcLogger = (Logger) LoggerFactory.getLogger(AsistenteService.class);
        Logger httpLogger = (Logger) LoggerFactory.getLogger("org.springframework.web.client");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        svcLogger.addAppender(appender);
        httpLogger.addAppender(appender);
        try {
            // 1. HTTP 429 Too Many Requests en ambos modelos -> cae a FAQ local
            RestClient.Builder b429 = RestClient.builder();
            MockRestServiceServer s429 = MockRestServiceServer.bindTo(b429).build();
            AsistenteService svc429 = new AsistenteService(fakeSecret, espRepo, srvRepo, b429.build());
            s429.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + fakeSecret))
                    .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
            s429.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=" + fakeSecret))
                    .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

            AsistenteService.AsistenteResponse r429 = svc429.consultar("¿Cómo reprogramo mi cita?");
            assertFalse(r429.geminiActivo());
            assertEquals("FAQ SIGESMED", r429.fuente());
            assertTrue(r429.respuesta().contains("2 horas antes"));
            assertFalse(r429.respuesta().contains(fakeSecret));
            s429.verify();

            // 2. HTTP 500 y 503 (5xx) -> cae a FAQ local
            RestClient.Builder b5xx = RestClient.builder();
            MockRestServiceServer s5xx = MockRestServiceServer.bindTo(b5xx).build();
            AsistenteService svc5xx = new AsistenteService(fakeSecret, espRepo, srvRepo, b5xx.build());
            s5xx.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=" + fakeSecret))
                    .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
            s5xx.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=" + fakeSecret))
                    .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

            AsistenteService.AsistenteResponse r5xx = svc5xx.consultar("¿Cuál es la ubicación?");
            assertFalse(r5xx.geminiActivo());
            assertEquals("FAQ SIGESMED", r5xx.fuente());
            assertTrue(r5xx.respuesta().contains("Alfonso Ugarte"));
            assertFalse(r5xx.respuesta().contains(fakeSecret));
            s5xx.verify();

            // 3. Timeout (SocketTimeoutException) -> cae a FAQ local sin filtrar clave
            RestClient timeoutClient = RestClient.builder()
                    .requestFactory((uri, method) -> {
                        throw new SocketTimeoutException("Read timed out calling " + uri);
                    })
                    .build();
            AsistenteService svcTimeout = new AsistenteService(fakeSecret, espRepo, srvRepo, timeoutClient);
            AsistenteService.AsistenteResponse rTimeout = svcTimeout.consultar("horario");
            assertFalse(rTimeout.geminiActivo());
            assertEquals("FAQ SIGESMED", rTimeout.fuente());
            assertTrue(rTimeout.respuesta().contains("351-6775"));
            assertFalse(rTimeout.respuesta().contains(fakeSecret));

            // Ningún log debe exponer la API key ficticia
            for (ILoggingEvent ev : appender.list) {
                assertFalse(ev.getFormattedMessage().contains(fakeSecret),
                        "La clave secreta no debe aparecer en logs");
            }
        } finally {
            svcLogger.detachAppender(appender);
            httpLogger.detachAppender(appender);
        }
    }

    @Test
    void consultarPublico_soloInfoPublicaYSiempreInvitaARegistrarse() {
        AsistenteService service = new AsistenteService("", espRepo, srvRepo);
        assertTrue(service.consultarPublico("¿Cuál es el horario?").respuesta().contains("8:00 a. m."));
        assertTrue(service.consultarPublico("¿Qué especialidades hay?").respuesta().contains("Pediatría general"));
        assertTrue(service.consultarPublico("¿Qué especialidades hay?").respuesta().contains("Crear cuenta"));
        assertTrue(service.consultarPublico("¿Dónde están ubicados?").respuesta().contains("Alfonso Ugarte"));
        assertTrue(service.consultarPublico("teléfono de contacto").respuesta().contains("351-6775"));
        assertTrue(service.consultarPublico("¿Qué medios de pago aceptan?").respuesta().contains("Yape"));
        assertTrue(service.consultarPublico("quiero reservar").respuesta().contains("Crear cuenta"));
        assertTrue(service.consultarPublico("").respuesta().contains("inicia sesión"));
        assertTrue(service.consultarPublico(null).respuesta().contains("inicia sesión"));
        assertTrue(service.consultarPublico("algo sin relación").respuesta().contains("inicia sesión"));
        String privado = service.consultarPublico("¿Cuándo es mi próxima cita?").respuesta();
        assertTrue(privado.contains("iniciar sesión"));
        assertFalse(service.consultarPublico("hola").geminiActivo());
        assertTrue(service.consultarPublico("x".repeat(500)).respuesta().contains("inicia sesión"));
    }
}
