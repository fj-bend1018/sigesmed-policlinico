package com.sigesmed.api.security;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.controller.AuthController;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.DoctorRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.RecepcionistaRepository;
import com.sigesmed.api.service.auth.AuthService;
import com.sigesmed.api.service.auth.LoginRateLimiter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(AuthController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class, LoginRateLimiter.class })
@TestPropertySource(properties = {
        "sigesmed.security.hsts-enabled=true",
        "sigesmed.security.cookie-secure=true"
})
class SecurityHardeningProdTest {

    @Autowired private MockMvc mvc;
    @MockitoBean private AuthService authService;
    @MockitoBean private PacienteRepository pacienteRepository;
    @MockitoBean private RecepcionistaRepository recepcionistaRepository;
    @MockitoBean private DoctorRepository doctorRepository;

    @Test
    void perfilProduccionHabilitaHstsYCookieXsrfSecure() throws Exception {
        MvcResult res = mvc.perform(get("/api/v1/csrf").secure(true))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Strict-Transport-Security", containsString("max-age=31536000")))
                .andReturn();

        Cookie xsrf = res.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(xsrf, "Debe emitir cookie XSRF-TOKEN");
        assertEquals("Lax", xsrf.getAttribute("SameSite"));
        assertTrue(xsrf.getSecure(), "XSRF-TOKEN debe marcar Secure en perfil prod");
        assertFalse(xsrf.isHttpOnly(), "XSRF-TOKEN debe ser legible por Angular (httpOnly=false)");
        assertEquals("/", xsrf.getPath());
    }
}
