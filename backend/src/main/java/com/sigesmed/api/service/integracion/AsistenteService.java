package com.sigesmed.api.service.integracion;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import tools.jackson.databind.JsonNode;
import com.sigesmed.api.repository.EspecialidadRepository;
import com.sigesmed.api.repository.ServicioComplementarioRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class AsistenteService {
    public record AsistenteResponse(String respuesta, String fuente, boolean geminiActivo) { }

    private final String geminiApiKey;
    private final EspecialidadRepository especialidadRepository;
    private final ServicioComplementarioRepository servicioRepository;
    private final RestClient restClient;

    @Autowired
    public AsistenteService(
            @Value("${sigesmed.gemini.api-key:}") String geminiApiKey,
            EspecialidadRepository especialidadRepository,
            ServicioComplementarioRepository servicioRepository) {
        this(geminiApiKey, especialidadRepository, servicioRepository, defaultRestClient());
    }

    AsistenteService(
            String geminiApiKey,
            EspecialidadRepository especialidadRepository,
            ServicioComplementarioRepository servicioRepository,
            RestClient restClient) {
        this.geminiApiKey = geminiApiKey == null ? "" : geminiApiKey.trim();
        this.especialidadRepository = especialidadRepository;
        this.servicioRepository = servicioRepository;
        this.restClient = restClient == null ? defaultRestClient() : restClient;
    }

    private static RestClient defaultRestClient() {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(4500);
        rf.setReadTimeout(9000);
        return RestClient.builder().requestFactory(rf).build();
    }

    public boolean isConfigurado() {
        return !geminiApiKey.isBlank();
    }

    public AsistenteResponse consultar(String pregunta) {
        String q = pregunta == null ? "" : pregunta.trim();
        if (q.isEmpty()) {
            return new AsistenteResponse("Escribe tu consulta sobre horarios, especialidades o ubicación del policlínico.",
                    "FAQ SIGESMED", isConfigurado());
        }
        String especialidades = especialidadRepository.findAll().stream()
                .map(e -> e.getNombre()).collect(Collectors.joining(", "));
        String servicios = servicioRepository.findAll().stream()
                .map(s -> s.getNombre()).collect(Collectors.joining(", "));

        if (isConfigurado()) {
            String systemPrompt = "Eres el asistente de orientación del Policlínico Infantil Nuestra Señora del Sagrado Corazón "
                    + "(San Gregorio, Ate, Lima). Responde en español, breve y amable, solo sobre citas, horarios (Lun-Sáb 8:00 a 20:00), "
                    + "ubicación (Av. Alfonso Ugarte con Av. La Esperanza), teléfonos ((01) 351-6775 / (01) 352-0695), "
                    + "especialidades (" + especialidades + ") y servicios (" + servicios + "). "
                    + "No des diagnósticos médicos ni pidas datos personales.";
            Map<String, Object> body = Map.of(
                    "contents", List.of(Map.of(
                            "role", "user",
                            "parts", List.of(Map.of("text", systemPrompt + "\n\nConsulta del usuario: " + q))
                    ))
            );
            List<String> urls = geminiApiKey.startsWith("AQ.")
                    ? List.of(
                            "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent?key={key}",
                            "https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.0-flash:generateContent?key={key}",
                            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={key}",
                            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key={key}")
                    : List.of(
                            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key={key}",
                            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key={key}");
            for (String endpoint : urls) {
                try {
                    JsonNode root = restClient.post()
                            .uri(endpoint, geminiApiKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(body)
                            .retrieve()
                            .body(JsonNode.class);
                    String text = root != null
                            ? root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("")
                            : "";
                    if (!text.isBlank()) {
                        return new AsistenteResponse(text.trim(), "Gemini Flash · SIGESMED", true);
                    }
                } catch (Exception ignored) {
                    // Probar siguiente endpoint o caer limpiamente a FAQ local.
                }
            }
        }
        return new AsistenteResponse(faqLocal(q, especialidades, servicios), "FAQ SIGESMED", false);
    }

    private static final String INVITACION =
            " Para reservar y ver tus citas, crea tu cuenta en «Crear cuenta» o, si ya tienes una, inicia sesión.";

    /**
     * Respuesta para visitantes sin sesión: solo información pública del policlínico, sin IA externa
     * y sin datos personales. Siempre sugiere crear una cuenta o iniciar sesión.
     */
    public AsistenteResponse consultarPublico(String pregunta) {
        String q = pregunta == null ? "" : pregunta.trim();
        if (q.length() > 300) {
            q = q.substring(0, 300);
        }
        String lower = q.toLowerCase(Locale.ROOT);
        String respuesta;
        if (lower.isEmpty()) {
            respuesta = "Hola, soy el asistente del policlínico. Puedo contarte los horarios de atención, "
                    + "las especialidades y la ubicación." + INVITACION;
        } else if (lower.contains("medios de pago") || lower.contains("formas de pago") || lower.contains("aceptan")) {
            respuesta = "Al reservar puedes pagar con tarjeta (Mercado Pago), Yape o Plin." + INVITACION;
        } else if (pideDatosPersonales(lower)) {
            respuesta = "Para consultar o gestionar tus citas, pagos, recetas y datos personales necesitas iniciar sesión. "
                    + "Si aún no tienes cuenta, puedes crearla gratis en «Crear cuenta».";
        } else if (lower.contains("horario") || lower.contains("a qué hora") || lower.contains("abre") || lower.contains("cierra")) {
            respuesta = "Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m." + INVITACION;
        } else if (lower.contains("especial") || lower.contains("servicio") || lower.contains("doctor")
                || lower.contains("médico") || lower.contains("medico") || lower.contains("pediatr")
                || lower.contains("laboratorio") || lower.contains("ecograf")) {
            String especialidades = especialidadRepository.findAll().stream()
                    .map(e -> e.getNombre()).collect(Collectors.joining(", "));
            String servicios = servicioRepository.findAll().stream()
                    .map(s -> s.getNombre()).collect(Collectors.joining(", "));
            respuesta = "Especialidades: " + (especialidades.isBlank() ? "Pediatría general, Medicina familiar" : especialidades)
                    + ". Servicios complementarios: " + (servicios.isBlank() ? "Laboratorio clínico, Ecografías" : servicios)
                    + "." + INVITACION;
        } else if (lower.contains("ubic") || lower.contains("direc") || lower.contains("llegar")
                || lower.contains("dónde") || lower.contains("donde")) {
            respuesta = "Estamos en la esquina de Av. Alfonso Ugarte con Av. La Esperanza, San Gregorio, Ate, Lima. "
                    + "Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m.";
        } else if (lower.contains("tel") || lower.contains("contact") || lower.contains("llam") || lower.contains("correo")) {
            respuesta = "Puedes llamarnos al (01) 351-6775 o (01) 352-0695, o escribirnos a psaludchosica@hotmail.com.";
        } else if (lower.contains("registr") || lower.contains("cuenta") || lower.contains("reserv")) {
            respuesta = "Para reservar una cita primero crea tu cuenta en «Crear cuenta». Si ya tienes una, inicia sesión." ;
        } else {
            respuesta = "Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m. en San Gregorio, Ate. "
                    + "Puedo contarte sobre horarios, especialidades y ubicación." + INVITACION;
        }
        return new AsistenteResponse(respuesta, "FAQ SIGESMED", false);
    }

    private static boolean pideDatosPersonales(String lower) {
        return lower.contains("mi cita") || lower.contains("próxima cita") || lower.contains("proxima cita") || lower.contains("mis cita") || lower.contains("mi pago")
                || lower.contains("mis pago") || lower.contains("mi receta") || lower.contains("mis receta")
                || lower.contains("resultado") || lower.contains("historial") || lower.contains("mi perfil")
                || lower.contains("mis datos") || lower.contains("cancelar") || lower.contains("reprogramar");
    }

    private String faqLocal(String q, String especialidades, String servicios) {
        String lower = q.toLowerCase();
        if (lower.contains("reprogram") || lower.contains("cancel")) {
            return "Puedes reprogramar o cancelar una cita reservada desde 'Mis citas' hasta 2 horas antes de la hora programada.";
        }
        if (lower.contains("ubic") || lower.contains("direc") || lower.contains("llegar")) {
            return "Estamos en la esquina de Av. Alfonso Ugarte con Av. La Esperanza, San Gregorio, Ate. Horario: Lun a Sáb de 8:00 a. m. a 8:00 p. m.";
        }
        if (lower.contains("especial") || lower.contains("servicio") || lower.contains("atend")) {
            return "Especialidades: " + (especialidades.isBlank() ? "Pediatría general, Medicina familiar" : especialidades)
                    + ". Servicios complementarios: " + (servicios.isBlank() ? "Laboratorio clínico, Ecografías" : servicios) + ".";
        }
        if (lower.contains("pago") || lower.contains("mercado")) {
            return "Puedes reservar en línea y pagar desde tu portal o en ventanilla el día de tu atención.";
        }
        return "Atendemos de lunes a sábado de 8:00 a. m. a 8:00 p. m. en San Gregorio, Ate. Central de recepción: (01) 351-6775 / (01) 352-0695.";
    }
}
