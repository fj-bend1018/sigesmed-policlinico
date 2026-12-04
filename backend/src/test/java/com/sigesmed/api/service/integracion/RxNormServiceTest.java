package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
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

class RxNormServiceTest {

    private MockRestServiceServer attachMockServer(RxNormService service) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        return server;
    }

    @Test
    void buscar_mapeaEspanolFiltraEmpaquesPriorizaScdYDeduplica() {
        RxNormService service = new RxNormService();
        MockRestServiceServer server = attachMockServer(service);

        server.expect(requestTo("https://rxnav.nlm.nih.gov/REST/drugs.json?name=acetaminophen"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "drugGroup": {
                            "conceptGroup": [
                              {
                                "tty": "BPCK",
                                "conceptProperties": [
                                  {"rxcui": "999", "name": "{1 (acetaminophen 500 MG / caffeine 65 MG Oral Tablet [Excedrin])}"}
                                ]
                              },
                              {
                                "tty": "SCD",
                                "conceptProperties": [
                                  {"rxcui": "198440", "name": "acetaminophen 500 MG Oral Tablet"},
                                  {"rxcui": "198440", "name": "acetaminophen 500 MG Oral Tablet [Tylenol]"},
                                  {"rxcui": "313782", "name": "acetaminophen 120 MG/5ML Oral Solution"},
                                  {"rxcui": "8888", "name": "acetaminophen 500 MG / chlorpheniramine 2 MG Oral Tablet"}
                                ]
                              },
                              {
                                "tty": "IN",
                                "conceptProperties": [
                                  {"rxcui": "161", "name": "acetaminophen"}
                                ]
                              }
                            ]
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        List<RxNormService.RxNormMatch> results = service.buscar("Paracetamol");

        assertEquals(3, results.size());
        assertEquals("198440", results.get(0).rxcui());
        assertEquals("Acetaminophen 500 MG Oral Tablet", results.get(0).nombre());
        assertEquals("SCD", results.get(0).tty());
        assertEquals("313782", results.get(1).rxcui());
        assertEquals("IN", results.get(2).tty());
        assertFalse(results.stream().anyMatch(r -> r.nombre().contains("{") || r.nombre().contains(" / ")));
        server.verify();
    }

    @Test
    void buscar_queryCortaOVaciaYFalloRetornanListaVacia() {
        RxNormService service = new RxNormService();
        MockRestServiceServer server = attachMockServer(service);

        assertTrue(service.buscar(null).isEmpty());
        assertTrue(service.buscar("a").isEmpty());
        server.verify();

        server.expect(requestTo("https://rxnav.nlm.nih.gov/REST/drugs.json?name=inexistente"))
                .andRespond(withServerError());

        assertTrue(service.buscar("inexistente").isEmpty());
        server.verify();
    }
}
