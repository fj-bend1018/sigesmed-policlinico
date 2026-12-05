package com.sigesmed.api.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.Optional;

import com.sigesmed.api.config.SpaCsrfTokenRequestHandler;
import com.sigesmed.api.controller.AuthController;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.dto.auth.LoginRequest;
import com.sigesmed.api.repository.DoctorRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.RecepcionistaRepository;
import com.sigesmed.api.service.auth.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class SecurityAndExceptionCoverageTest {

    void dummyMethod(String arg) { }

    @Test
    void globalExceptionHandler_cubreTodasLasRamasYMensajesVacios() throws Exception {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        WebRequest nonServletReq = mock(WebRequest.class);

        assertEquals("Bad Request", handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.BAD_REQUEST, null), nonServletReq).getBody().message());
        assertEquals("Bad Request", handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "   "), nonServletReq).getBody().message());
        assertEquals("Dato inválido", handler.handleResponseStatus(
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dato inválido"), nonServletReq).getBody().message());

        assertEquals("Solicitud inválida", handler.handleIllegalArgument(
                new IllegalArgumentException((String) null), nonServletReq).getBody().message());
        assertEquals("Solicitud inválida", handler.handleIllegalArgument(
                new IllegalArgumentException("   "), nonServletReq).getBody().message());
        assertEquals("Error argumento", handler.handleIllegalArgument(
                new IllegalArgumentException("Error argumento"), nonServletReq).getBody().message());

        BeanPropertyBindingResult binding = new BeanPropertyBindingResult(new Object(), "obj");
        binding.addError(new FieldError("obj", "campo", ""));
        MethodParameter param = new MethodParameter(
                SecurityAndExceptionCoverageTest.class.getDeclaredMethod("dummyMethod", String.class), 0);
        MethodArgumentNotValidException manv = new MethodArgumentNotValidException(param, binding);
        assertEquals("Solicitud inválida", handler.handleValidation(manv, nonServletReq).getBody().message());

        assertEquals(415, handler.handleUnsupportedMedia(
                new HttpMediaTypeNotSupportedException(MediaType.TEXT_PLAIN, java.util.List.of(MediaType.APPLICATION_JSON)),
                nonServletReq).getStatusCode().value());
        assertEquals(405, handler.handleMethodNotAllowed(
                new HttpRequestMethodNotSupportedException("TRACE", java.util.List.of("GET")),
                nonServletReq).getStatusCode().value());
        assertEquals(404, handler.handleNotFound(
                new NoResourceFoundException(HttpMethod.GET, "/no-existe", "No existe el recurso solicitado."),
                nonServletReq).getStatusCode().value());
        assertEquals(409, handler.handleConflict(
                new DataIntegrityViolationException("dup"), nonServletReq).getStatusCode().value());
        assertEquals(500, handler.handleUnexpected(
                new RuntimeException("boom"), nonServletReq).getStatusCode().value());
    }

    @Test
    void spaCsrfTokenRequestHandler_resuelveConYSinCabecera() {
        SpaCsrfTokenRequestHandler handler = new SpaCsrfTokenRequestHandler();
        DefaultCsrfToken token = new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "plain-token-value");

        MockHttpServletRequest withHeader = new MockHttpServletRequest();
        withHeader.addHeader("X-XSRF-TOKEN", "plain-token-value");
        assertEquals("plain-token-value", handler.resolveCsrfTokenValue(withHeader, token));

        MockHttpServletRequest withoutHeader = new MockHttpServletRequest();
        // Sin cabecera delega a XorCsrfTokenRequestAttributeHandler (param _csrf ausente -> null)
        handler.handle(withoutHeader, new MockHttpServletResponse(), () -> token);
        handler.resolveCsrfTokenValue(withoutHeader, token);
    }

    @Test
    void authController_sesionesExistentes_forwardedFor_yNombresFallback() {
        AuthService authService = mock(AuthService.class);
        SecurityContextRepository secRepo = mock(SecurityContextRepository.class);
        PacienteRepository pacRepo = mock(PacienteRepository.class);
        RecepcionistaRepository recRepo = mock(RecepcionistaRepository.class);
        DoctorRepository docRepo = mock(DoctorRepository.class);
        AuthController controller = new AuthController(authService, secRepo, pacRepo, recRepo, docRepo);

        Usuario pacUser = new Usuario("70000010", "h", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(pacUser, "id", 10L);
        when(authService.autenticar("70000010", "Clave123")).thenReturn(pacUser);
        when(pacRepo.findByUsuario_Id(10L)).thenReturn(Optional.empty());

        MockHttpServletRequest reqWithSession = new MockHttpServletRequest();
        reqWithSession.getSession(true);
        reqWithSession.addHeader("X-Forwarded-For", "198.51.100.10, 10.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();

        assertEquals("Paciente", controller.login(new LoginRequest("70000010", "Clave123"), reqWithSession, res).nombre());

        // Logout sin sesión activa -> 204 sin fallo
        assertEquals(204, controller.logout(new MockHttpServletRequest()).getStatusCode().value());

        // Bloqueo (423) y excepción no-auth en login con X-Forwarded-For blanco
        when(authService.autenticar("70000011", "x")).thenThrow(new ApiException(HttpStatus.LOCKED, "Bloqueado"));
        MockHttpServletRequest reqBlankFwd = new MockHttpServletRequest();
        reqBlankFwd.addHeader("X-Forwarded-For", "   ");
        reqBlankFwd.setRemoteAddr("192.0.2.15");
        assertThrows(ApiException.class, () -> controller.login(new LoginRequest("70000011", "x"), reqBlankFwd, res));

        when(authService.autenticar("70000012", "x")).thenThrow(new ApiException(HttpStatus.BAD_REQUEST, "Otro"));
        assertThrows(ApiException.class, () -> controller.login(new LoginRequest("70000012", "x"), reqBlankFwd, res));
    }
}
