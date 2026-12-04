package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class FeriadosServiceTest {

    private MockRestServiceServer attachMockServer(FeriadosService service) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        return server;
    }

    @Test
    void obtenerFeriados_exitoNagerYUsaCacheEnSegundaLlamada() {
        FeriadosService service = new FeriadosService();
        MockRestServiceServer server = attachMockServer(service);

        server.expect(once(), requestTo("https://date.nager.at/api/v3/PublicHolidays/2026/PE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        [
                          {"date":"2026-07-28","localName":"Día de la Independencia","name":"Independence Day","fixed":true},
                          {"date":"2026-12-25","localName":"Navidad","name":"Christmas Day","fixed":true}
                        ]
                        """, MediaType.APPLICATION_JSON));

        List<FeriadosService.FeriadoPeru> first = service.obtenerFeriados(2026);
        List<FeriadosService.FeriadoPeru> second = service.obtenerFeriados(2026);

        assertEquals(2, first.size());
        assertEquals("Día de la Independencia", first.getFirst().nombreLocal());
        assertEquals(first, second);
        server.verify();
    }

    @Test
    void obtenerFeriados_cuandoFallaApiUsaRespaldoNacionalPeru() {
        FeriadosService service = new FeriadosService();
        MockRestServiceServer server = attachMockServer(service);

        server.expect(once(), requestTo("https://date.nager.at/api/v3/PublicHolidays/2027/PE"))
                .andRespond(withServerError());

        List<FeriadosService.FeriadoPeru> fallback = service.obtenerFeriados(2027);

        assertEquals(14, fallback.size());
        assertTrue(fallback.stream().anyMatch(f -> "2027-07-28".equals(f.fecha())));
        assertTrue(fallback.stream().anyMatch(f -> "Navidad".equals(f.nombreLocal())));
        server.verify();
    }
}
