package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

class ReniecServiceTest {

    private MockRestServiceServer attachMockServer(ReniecService service) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
        return server;
    }

    @Test
    void consultar_apisperuExitoRetornaDatosYGenero() {
        ReniecService service = new ReniecService("apisperu", "TOKEN_RENIEC_TEST");
        MockRestServiceServer server = attachMockServer(service);

        server.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/72050729?token=TOKEN_RENIEC_TEST"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"nombres":"FABRIZIO JHAIR","apellidoPaterno":"DURAND","apellidoMaterno":"BENDEZU"}
                        """, MediaType.APPLICATION_JSON));

        ProveedorDni.DniLookupResult res = service.consultar("72050729");

        assertTrue(res.configurado());
        assertEquals("72050729", res.dni());
        assertEquals("FABRIZIO JHAIR", res.nombres());
        assertEquals("DURAND", res.apellidoPaterno());
        assertEquals("BENDEZU", res.apellidoMaterno());
        assertEquals("MASCULINO", res.genero());
        assertEquals("apisperu", res.fuente());
        server.verify();
    }

    @Test
    void consultar_endpointPeExitoYGeneroExplicito() {
        ReniecService service = new ReniecService("endpoint.pe", "TOKEN_ENDPOINT_TEST");
        MockRestServiceServer server = attachMockServer(service);

        server.expect(requestTo("https://api.endpoint.pe/v1/dni/70000001"))
                .andExpect(header("Authorization", "Bearer TOKEN_ENDPOINT_TEST"))
                .andRespond(withSuccess("""
                        {"data":{"nombres":"MARIA ELENA","apellido_paterno":"QUISPE","apellido_materno":"SOTO","sexo":"F"}}
                        """, MediaType.APPLICATION_JSON));

        ProveedorDni.DniLookupResult res = service.consultar("70000001");

        assertTrue(res.configurado());
        assertEquals("endpoint.pe", res.fuente());
        assertEquals("FEMENINO", res.genero());
        assertEquals("MARIA ELENA QUISPE SOTO", res.nombreCompleto());
        server.verify();
    }

    @Test
    void consultar_dniMalFormadoLanzaIllegalArgumentException() {
        ReniecService service = new ReniecService("apisperu", "TOKEN_RENIEC_TEST");

        assertThrows(IllegalArgumentException.class, () -> service.consultar("1234567"));
        assertThrows(IllegalArgumentException.class, () -> service.consultar("1234567A"));
        assertThrows(IllegalArgumentException.class, () -> service.consultar(null));
    }

    @Test
    void consultar_sinTokenRetornaNoConfiguradoYSinLlamadaHttp() {
        ReniecService service = new ReniecService("apisperu", "");
        MockRestServiceServer server = attachMockServer(service);

        ProveedorDni.DniLookupResult res = service.consultar("72050729");

        assertFalse(service.isConfigurado());
        assertFalse(res.configurado());
        assertTrue(res.mensaje().contains("no configurada"));
        server.verify();
    }

    @Test
    void consultar_timeoutManejaExcepcionSinRomper() {
        ReniecService service = new ReniecService("apisperu", "TOKEN_RENIEC_TEST");
        MockRestServiceServer server = attachMockServer(service);

        server.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/72050729?token=TOKEN_RENIEC_TEST"))
                .andRespond(req -> {
                    throw new ResourceAccessException("Read timed out", new SocketTimeoutException("timeout"));
                });

        ProveedorDni.DniLookupResult res = service.consultar("72050729");

        assertTrue(res.configurado());
        assertEquals("", res.nombres());
        assertTrue(res.mensaje().contains("No se pudo consultar"));
        server.verify();
    }

    @Test
    void consultar_casosLimiteNoEncontradoYHeuristicaGenero() {
        ReniecService endpointAlias = new ReniecService("endpoint", "TOK");
        MockRestServiceServer s1 = attachMockServer(endpointAlias);
        s1.expect(requestTo("https://api.endpoint.pe/v1/dni/70000010"))
                .andRespond(withSuccess("{\"data\":{}}", MediaType.APPLICATION_JSON));
        ProveedorDni.DniLookupResult noDataEndpoint = endpointAlias.consultar("70000010");
        assertEquals("endpoint.pe", noDataEndpoint.fuente());
        assertTrue(noDataEndpoint.mensaje().contains("No se encontraron datos"));
        s1.verify();

        ReniecService apisperuNull = new ReniecService(null, " TOK ");
        MockRestServiceServer s2 = attachMockServer(apisperuNull);
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000011?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"\"}", MediaType.APPLICATION_JSON));
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000012?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"Xyz\",\"apellidoPaterno\":\"P\",\"apellidoMaterno\":\"M\",\"genero\":\"1\"}", MediaType.APPLICATION_JSON));
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000013?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"Xyz\",\"genero\":\"MUJER\"}", MediaType.APPLICATION_JSON));
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000014?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"María Sofía\"}", MediaType.APPLICATION_JSON));
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000015?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"Sura\",\"sexo\":\"OTRO\"}", MediaType.APPLICATION_JSON));
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000016?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"Kael\"}", MediaType.APPLICATION_JSON));
        s2.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000017?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"Bex\"}", MediaType.APPLICATION_JSON));

        ProveedorDni.DniLookupResult noDataApi = apisperuNull.consultar("70000011");
        assertEquals("apisperu", noDataApi.fuente());
        assertEquals("", noDataApi.genero());
        assertEquals("MASCULINO", apisperuNull.consultar("70000012").genero());
        assertEquals("FEMENINO", apisperuNull.consultar("70000013").genero());
        assertEquals("FEMENINO", apisperuNull.consultar("70000014").genero());
        assertEquals("FEMENINO", apisperuNull.consultar("70000015").genero());
        assertEquals("MASCULINO", apisperuNull.consultar("70000016").genero());
        assertEquals("", apisperuNull.consultar("70000017").genero());
        s2.verify();

        ReniecService nullTok = new ReniecService("apisperu", null);
        assertFalse(nullTok.isConfigurado());

        ReniecService variants = new ReniecService("apisperu", "TOK");
        MockRestServiceServer s3 = attachMockServer(variants);
        s3.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000021?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"X\",\"sexo\":\"M\"}", MediaType.APPLICATION_JSON));
        s3.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000022?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"X\",\"sexo\":\"HOMBRE\"}", MediaType.APPLICATION_JSON));
        s3.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000023?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"X\",\"sexo\":\"MASCULINO\"}", MediaType.APPLICATION_JSON));
        s3.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000024?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"X\",\"sexo\":\"FEMENINO\"}", MediaType.APPLICATION_JSON));
        s3.expect(requestTo("https://dniruc.apisperu.com/api/v1/dni/70000025?token=TOK"))
                .andRespond(withSuccess("{\"nombres\":\"X\",\"sexo\":\"2\"}", MediaType.APPLICATION_JSON));
        assertEquals("MASCULINO", variants.consultar("70000021").genero());
        assertEquals("MASCULINO", variants.consultar("70000022").genero());
        assertEquals("MASCULINO", variants.consultar("70000023").genero());
        assertEquals("FEMENINO", variants.consultar("70000024").genero());
        assertEquals("FEMENINO", variants.consultar("70000025").genero());
        s3.verify();
    }
}
