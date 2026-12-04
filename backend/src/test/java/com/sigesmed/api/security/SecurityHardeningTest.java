package com.sigesmed.api.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

import com.sigesmed.api.config.SecurityConfiguration;
import com.sigesmed.api.controller.AuthController;
import com.sigesmed.api.exception.ApiException;
import com.sigesmed.api.exception.GlobalExceptionHandler;
import com.sigesmed.api.repository.DoctorRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.RecepcionistaRepository;
import com.sigesmed.api.service.auth.AuthService;
import com.sigesmed.api.service.auth.LoginRateLimiter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthController.class)
@Import({ SecurityConfiguration.class, GlobalExceptionHandler.class, LoginRateLimiter.class })
class SecurityHardeningTest {

    @Autowired private MockMvc mvc;
    @Autowired private CookieCsrfTokenRepository csrfTokenRepository;
    @MockitoBean private AuthService authService;
    @MockitoBean private PacienteRepository pacienteRepository;
    @MockitoBean private RecepcionistaRepository recepcionistaRepository;
    @MockitoBean private DoctorRepository doctorRepository;

    @Test
    void cabecerasDeSeguridadHttpPresentesEnRespuestas() throws Exception {
        mvc.perform(get("/api/v1/csrf"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("Permissions-Policy", containsString("camera=()")));
    }

    @Test
    void corsLimitaOrigenAlFrontendConfiguradoYRechazaOrigenMalicioso() throws Exception {
        mvc.perform(options("/api/v1/csrf")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));

        mvc.perform(options("/api/v1/csrf")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void rutasInternasActuatorSwaggerH2NoEstanExpuestas() throws Exception {
        for (String path : List.of("/actuator", "/actuator/health", "/swagger-ui/index.html", "/v3/api-docs", "/h2-console")) {
            int status = mvc.perform(get(path)).andReturn().getResponse().getStatus();
            assertTrue(status == 401 || status == 403 || status == 404,
                    "Ruta sensible expuesta inesperadamente " + path + " -> " + status);
        }
    }

    @Test
    void excepcionesInesperadasYDeSqlNoExponenStackTracesNiMensajesSql() throws Exception {
        when(authService.autenticar(anyString(), anyString()))
                .thenThrow(new RuntimeException("NullPointer at com.sigesmed.api: SELECT password_hash FROM usuario WHERE id=1"));

        mvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("10.0.0.10"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identificador\":\"70000001\",\"clave\":\"ClaveSegura1\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Error interno"))
                .andExpect(content().string(not(containsString("SELECT"))))
                .andExpect(content().string(not(containsString("password_hash"))))
                .andExpect(content().string(not(containsString("NullPointer"))));

        when(authService.registrarPaciente(any()))
                .thenThrow(new DataIntegrityViolationException("ERROR: duplicate key value violates unique constraint \"usuario_dni_key\""));

        mvc.perform(post("/api/v1/auth/registro")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"Ana\",\"apellidoPaterno\":\"Torres\",\"dni\":\"70000002\",\"fechaNacimiento\":\"1995-05-20\",\"correo\":\"ana2@test.pe\",\"clave\":\"ClaveSegura1\"}"))
                .andExpect(status().isConflict())
                .andExpect(content().string(not(containsString("usuario_dni_key"))))
                .andExpect(content().string(not(containsString("duplicate key"))));
    }

    @Test
    void loginSuperaLimitePorIpYDevuelve429() throws Exception {
        when(authService.autenticar(anyString(), anyString()))
                .thenThrow(new ApiException(HttpStatus.UNAUTHORIZED, "Credenciales inválidas"));

        for (int i = 0; i < 10; i++) {
            String dni = String.format("700001%02d", i);
            mvc.perform(post("/api/v1/auth/login")
                            .with(csrf())
                            .with(req -> { req.setRemoteAddr("203.0.113.77"); return req; })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"identificador\":\"" + dni + "\",\"clave\":\"MalaClave1\"}"))
                    .andExpect(status().isUnauthorized());
        }

        // Intento 11 desde la misma IP (incluso con otro DNI): debe devolver 429 Too Many Requests
        mvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("203.0.113.77"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identificador\":\"70000199\",\"clave\":\"MalaClave1\"}"))
                .andExpect(status().isTooManyRequests());

        // Otra IP distinta no queda bloqueada
        mvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .with(req -> { req.setRemoteAddr("203.0.113.88"); return req; })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identificador\":\"70000199\",\"clave\":\"MalaClave1\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registroYRestablecerRechazanContrasenasDebilesCon400() throws Exception {
        for (String debil : List.of("1234567", "abcdefgh", "12345678", "ab12")) {
            mvc.perform(post("/api/v1/auth/registro")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"nombre\":\"Ana\",\"apellidoPaterno\":\"Torres\",\"dni\":\"70000009\",\"fechaNacimiento\":\"1995-05-20\",\"correo\":\"debil@test.pe\",\"clave\":\"" + debil + "\"}"))
                    .andExpect(status().isBadRequest());

            mvc.perform(post("/api/v1/auth/restablecer")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"tok-test-123\",\"nuevaClave\":\"" + debil + "\"}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void auditoriaEstaticaLogsSinDatosClinicosNiContrasenasNiTokensIntegracion() throws Exception {
        Path mainJava = Path.of("src/main/java");
        try (Stream<Path> files = Files.walk(mainJava)) {
            List<Path> javaFiles = files.filter(p -> p.toString().endsWith(".java")).toList();
            assertFalse(javaFiles.isEmpty());
            for (Path p : javaFiles) {
                String content = Files.readString(p);
                for (String line : content.split("\n")) {
                    String trimmed = line.trim();
                    if (trimmed.contains("log.") || trimmed.contains("logger.") || trimmed.contains("System.out") || trimmed.contains("System.err")) {
                        String lower = trimmed.toLowerCase();
                        assertFalse(lower.contains("notasclinicas") || lower.contains("diagnostico") || lower.contains("motivoconsulta"),
                                "Log con datos clínicos en " + p + ": " + trimmed);
                        assertFalse(lower.contains("password") || lower.contains("clave") || lower.contains("accesstoken") || lower.contains("webhooksecret"),
                                "Log con posible credencial en " + p + ": " + trimmed);
                    }
                }
            }
        }
    }

    @Test
    void cookieCsrfTieneSameSiteLaxYPerfilProdDefineCookiesSeguras() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/csrf");
        MockHttpServletResponse res = new MockHttpServletResponse();
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(req), req, res);

        Cookie xsrf = res.getCookie("XSRF-TOKEN");
        assertNotNull(xsrf, "Debe emitir cookie XSRF-TOKEN");
        assertEquals("Lax", xsrf.getAttribute("SameSite"));
        assertEquals("/", xsrf.getPath());
        assertFalse(xsrf.isHttpOnly());
        assertFalse(xsrf.getSecure());

        Properties prodProps = new Properties();
        try (var in = new ClassPathResource("application-prod.properties").getInputStream()) {
            prodProps.load(in);
        }
        assertEquals("true", prodProps.getProperty("server.servlet.session.cookie.http-only"));
        assertEquals("true", prodProps.getProperty("server.servlet.session.cookie.secure"));
        assertEquals("lax", prodProps.getProperty("server.servlet.session.cookie.same-site"));
        assertEquals("true", prodProps.getProperty("sigesmed.security.hsts-enabled"));
        assertEquals("true", prodProps.getProperty("sigesmed.security.cookie-secure"));
    }
}
