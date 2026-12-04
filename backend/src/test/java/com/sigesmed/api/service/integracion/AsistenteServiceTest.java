package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.ServicioComplementario;
import com.sigesmed.api.repository.EspecialidadRepository;
import com.sigesmed.api.repository.ServicioComplementarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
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
}
