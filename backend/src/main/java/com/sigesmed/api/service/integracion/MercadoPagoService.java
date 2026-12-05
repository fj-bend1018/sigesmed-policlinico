package com.sigesmed.api.service.integracion;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import tools.jackson.databind.JsonNode;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.EstadoPago;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.PagoRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MercadoPagoService {
    public record PreferenciaResult(boolean configurado, String preferenceId, String initPoint, String sandboxInitPoint, String mensaje) { }
    public record VerificacionResult(String estado, String paymentId, Long citaId, String detalle) { }

    private static final long MAX_WEBHOOK_SKEW_SECONDS = 300L;

    private final String accessToken;
    private final String webhookSecret;
    private final boolean permitirWebhookSinFirma;
    private final String frontendOrigin;
    private final String returnUrl;
    private final String notificationUrl;
    private final Set<String> allowedReturnHosts;
    private final Clock clock;
    private final CitaRepository citaRepository;
    private final PagoRepository pagoRepository;
    private final PagoTransaccionRepository transaccionRepository;
    private final RestClient restClient;
    private final Map<Long, PreferenciaResult> preferenciaCache = new ConcurrentHashMap<>();

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            String frontendOrigin,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, false, frontendOrigin, frontendOrigin, "localhost,127.0.0.1",
                Clock.systemUTC(), citaRepository, pagoRepository, transaccionRepository);
    }

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            boolean permitirWebhookSinFirma,
            String frontendOrigin,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, permitirWebhookSinFirma, frontendOrigin, frontendOrigin, "localhost,127.0.0.1",
                Clock.systemUTC(), citaRepository, pagoRepository, transaccionRepository);
    }

    @Autowired
    public MercadoPagoService(
            @Value("${sigesmed.mercadopago.access-token:}") String accessToken,
            @Value("${sigesmed.mercadopago.webhook-secret:}") String webhookSecret,
            @Value("${sigesmed.mp.permitir-webhook-sin-firma:false}") boolean permitirWebhookSinFirma,
            @Value("${sigesmed.frontend-origin:http://localhost:4200}") String frontendOrigin,
            @Value("${sigesmed.mp.return-url:${sigesmed.frontend-origin:http://localhost:4200}}") String returnUrl,
            @Value("${sigesmed.mp.allowed-return-hosts:localhost,127.0.0.1}") String allowedReturnHostsRaw,
            @Value("${sigesmed.mp.notification-url:}") String notificationUrl,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, permitirWebhookSinFirma, frontendOrigin, returnUrl, allowedReturnHostsRaw,
                notificationUrl,
                Clock.systemUTC(), citaRepository, pagoRepository, transaccionRepository);
    }

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            boolean permitirWebhookSinFirma,
            String frontendOrigin,
            String returnUrl,
            String allowedReturnHostsRaw,
            Clock clock,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, permitirWebhookSinFirma, frontendOrigin, returnUrl, allowedReturnHostsRaw,
                "", clock, citaRepository, pagoRepository, transaccionRepository);
    }

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            boolean permitirWebhookSinFirma,
            String frontendOrigin,
            String returnUrl,
            String allowedReturnHostsRaw,
            String notificationUrl,
            Clock clock,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        this.permitirWebhookSinFirma = permitirWebhookSinFirma;
        this.frontendOrigin = frontendOrigin == null ? "" : frontendOrigin.trim();
        String effectiveReturn = (returnUrl == null || returnUrl.isBlank()) ? this.frontendOrigin : returnUrl.trim();
        this.returnUrl = stripTrailingSlash(effectiveReturn);
        this.notificationUrl = notificationUrl == null ? "" : notificationUrl.trim();
        this.allowedReturnHosts = parseAllowedHosts(allowedReturnHostsRaw);
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.citaRepository = citaRepository;
        this.pagoRepository = pagoRepository;
        this.transaccionRepository = transaccionRepository;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(4500);
        rf.setReadTimeout(7000);
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    public boolean isConfigurado() {
        return !accessToken.isBlank();
    }

    @Transactional
    public PreferenciaResult crearPreferenciaParaUsuario(Long citaId, BigDecimal monto, Long usuarioId) {
        Cita cita = citaRepository.findByIdForUpdate(citaId)
                .or(() -> citaRepository.findById(citaId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        if (usuarioId == null || !cita.getPaciente().getUsuario().getId().equals(usuarioId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el titular puede iniciar el pago.");
        }
        return crearPreferenciaConCita(cita, monto);
    }

    @Transactional
    public PreferenciaResult crearPreferencia(Long citaId, BigDecimal monto) {
        Cita cita = citaRepository.findByIdForUpdate(citaId)
                .or(() -> citaRepository.findById(citaId))
                .orElseThrow(() -> new IllegalArgumentException("Cita no encontrada."));
        return crearPreferenciaConCita(cita, monto);
    }

    private PreferenciaResult crearPreferenciaConCita(Cita cita, BigDecimal monto) {
        if (cita.getPago() != null || cita.getEstado() == EstadoCita.CONFIRMADA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cita ya cuenta con un pago confirmado.");
        }
        List<PagoTransaccion> previas = transaccionRepository.findByCita_IdOrderByCreadoEnDesc(cita.getId());
        if (previas.stream().anyMatch(tx -> "APROBADO".equalsIgnoreCase(tx.getEstado()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cita ya registra una transacción aprobada.");
        }
        var pendientePrev = previas.stream()
                .filter(tx -> "PENDIENTE".equalsIgnoreCase(tx.getEstado()))
                .findFirst();

        BigDecimal importe = monto != null && monto.compareTo(BigDecimal.ZERO) > 0
                ? monto : new BigDecimal("40.00");
        String titulo = cita.getServicioComplementario() != null
                ? cita.getServicioComplementario().getNombre()
                : (cita.getEspecialidad() != null ? "Consulta " + cita.getEspecialidad().getNombre() : "Cita médica SIGESMED");

        if (!isConfigurado()) {
            if (pendientePrev.isEmpty()) {
                transaccionRepository.save(new PagoTransaccion(cita, "MERCADOPAGO_SANDBOX", null, null,
                        "PENDIENTE", importe, "Mercado Pago Sandbox pendiente de SIGESMED_MP_ACCESS_TOKEN en .env"));
            }
            return new PreferenciaResult(false, "", "", "",
                    "Mercado Pago no configurado (define SIGESMED_MP_ACCESS_TOKEN en .env para generar checkout real).");
        }

        if (pendientePrev.isPresent()
                && pendientePrev.get().getPreferenceId() != null
                && !pendientePrev.get().getPreferenceId().isBlank()) {
            String existingPrefId = pendientePrev.get().getPreferenceId();
            PreferenciaResult cached = preferenciaCache.get(cita.getId());
            if (cached != null && existingPrefId.equals(cached.preferenceId())) {
                return cached;
            }
            return new PreferenciaResult(true, existingPrefId, "", "", "Preferencia pendiente ya registrada.");
        }

        String validatedReturnBase = validarReturnUrlBase(returnUrl, allowedReturnHosts);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", List.of(Map.of(
                "title", titulo + " · Cita #" + cita.getId(),
                "quantity", 1,
                "currency_id", "PEN",
                "unit_price", importe
        )));
        body.put("external_reference", String.valueOf(cita.getId()));
        body.put("back_urls", Map.of(
                "success", validatedReturnBase + "/citas/" + cita.getId() + "/pago?mp=success",
                "pending", validatedReturnBase + "/citas/" + cita.getId() + "/pago?mp=pending",
                "failure", validatedReturnBase + "/citas/" + cita.getId() + "/pago?mp=failure"
        ));
        if (validatedReturnBase.toLowerCase(Locale.ROOT).startsWith("https://")) {
            body.put("auto_return", "approved");
        }
        if (!notificationUrl.isBlank()) {
            body.put("notification_url", validarNotificationUrl(notificationUrl));
        }
        try {
            JsonNode res = restClient.post()
                    .uri("https://api.mercadopago.com/checkout/preferences")
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            String prefId = res != null ? res.path("id").asText("") : "";
            String initPoint = res != null ? res.path("init_point").asText("") : "";
            String sandboxPoint = res != null ? res.path("sandbox_init_point").asText("") : "";
            transaccionRepository.save(new PagoTransaccion(cita, "MERCADOPAGO_SANDBOX", null, prefId,
                    "PENDIENTE", importe, "Preferencia creada en Mercado Pago Sandbox"));
            PreferenciaResult result = new PreferenciaResult(true, prefId, initPoint, sandboxPoint, "Preferencia creada.");
            if (!prefId.isBlank()) {
                if (preferenciaCache.size() > 1000) {
                    preferenciaCache.clear();
                }
                preferenciaCache.put(cita.getId(), result);
            }
            return result;
        } catch (Exception ex) {
            transaccionRepository.save(new PagoTransaccion(cita, "MERCADOPAGO_SANDBOX", null, null,
                    "PENDIENTE", importe, "Mercado Pago no respondió al generar preferencia; puedes usar simulación local."));
            return new PreferenciaResult(false, "", "", "",
                    "No se pudo conectar con Mercado Pago en este momento. Puedes usar los métodos demostrativos abajo.");
        }
    }

    public boolean validarFirmaWebhook(String xSignature, String xRequestId, String dataId) {
        if (webhookSecret.isBlank()) {
            return permitirWebhookSinFirma;
        }
        if (xSignature == null || xRequestId == null || dataId == null) return false;
        String ts = "";
        String v1 = "";
        for (String part : xSignature.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2) {
                if ("ts".equals(kv[0].trim())) ts = kv[1].trim();
                if ("v1".equals(kv[0].trim())) v1 = kv[1].trim();
            }
        }
        if (ts.isBlank() || v1.isBlank() || !ts.matches("^[0-9]+$")) return false;
        long tsSeconds;
        try {
            tsSeconds = Long.parseLong(ts);
        } catch (NumberFormatException ex) {
            return false;
        }
        long nowSeconds = clock.instant().getEpochSecond();
        if (Math.abs(nowSeconds - tsSeconds) > MAX_WEBHOOK_SKEW_SECONDS) {
            return false;
        }
        try {
            String manifest = "id:" + dataId + ";request-id:" + xRequestId + ";ts:" + ts + ";";
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] raw = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : raw) hex.append(String.format("%02x", b));
            return MessageDigest.isEqual(hex.toString().getBytes(StandardCharsets.UTF_8),
                    v1.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            return false;
        }
    }

    public static String validarReturnUrlBase(String candidateUrl, Set<String> allowedHosts) {
        if (candidateUrl == null || candidateUrl.isBlank()) {
            throw new IllegalArgumentException("URL de retorno de Mercado Pago no configurada.");
        }
        URI uri;
        try {
            uri = URI.create(candidateUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("URL de retorno de Mercado Pago inválida.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if ((!"http".equals(scheme) && !"https".equals(scheme))
                || uri.getUserInfo() != null
                || uri.getRawFragment() != null
                || uri.getHost() == null) {
            throw new IllegalArgumentException("URL de retorno de Mercado Pago no permitida.");
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (allowedHosts == null || !allowedHosts.contains(host)) {
            throw new IllegalArgumentException("Host de retorno de Mercado Pago no autorizado: " + host);
        }
        return stripTrailingSlash(uri.toString());
    }

    public static String validarNotificationUrl(String candidateUrl) {
        if (candidateUrl == null || candidateUrl.isBlank()) {
            throw new IllegalArgumentException("URL de notificación de Mercado Pago no configurada.");
        }
        URI uri;
        try {
            uri = URI.create(candidateUrl.trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("URL de notificación de Mercado Pago inválida.");
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null
                || uri.getRawFragment() != null
                || uri.getRawQuery() != null
                || !"/api/v1/pagos/mercadopago/webhook".equals(uri.getPath())) {
            throw new IllegalArgumentException("La URL de notificación debe ser HTTPS y apuntar al webhook de SIGESMED.");
        }
        return uri.toString();
    }

    private static Set<String> parseAllowedHosts(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(s -> s.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static String stripTrailingSlash(String value) {
        if (value == null) return "";
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }

    @Transactional
    public VerificacionResult verificarYRegistrarPagoParaUsuario(String paymentId, Long usuarioId, String role) {
        if (paymentId == null || paymentId.isBlank() || paymentId.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "paymentId inválido.");
        }
        String cleanId = paymentId.trim();
        boolean esPaciente = "PACIENTE".equals(role);
        if (!isConfigurado()) {
            return new VerificacionResult("PENDIENTE", cleanId, null, "Integración no configurada o paymentId vacío.");
        }
        var existingOpt = transaccionRepository.findByExternalId(cleanId);
        if (existingOpt.isPresent()) {
            PagoTransaccion existing = existingOpt.get();
            if (esPaciente && (usuarioId == null || !existing.getCita().getPaciente().getUsuario().getId().equals(usuarioId))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes verificar pagos de otra cuenta.");
            }
            return new VerificacionResult(existing.getEstado(), cleanId, existing.getCita().getId(), existing.getDetalle());
        }
        JsonNode pay = restClient.get()
                .uri("https://api.mercadopago.com/v1/payments/{id}", cleanId)
                .header("Authorization", "Bearer " + accessToken)
                .retrieve()
                .body(JsonNode.class);
        if (pay == null) {
            return new VerificacionResult("PENDIENTE", cleanId, null, "Sin respuesta del proveedor.");
        }
        String status = pay.path("status").asText("pending");
        String extRef = pay.path("external_reference").asText("");
        BigDecimal amount = pay.path("transaction_amount").decimalValue();
        Long citaId = extRef.matches("^[0-9]+$") ? Long.parseLong(extRef) : null;
        String mapped = "approved".equalsIgnoreCase(status) ? "APROBADO"
                : ("rejected".equalsIgnoreCase(status) || "cancelled".equalsIgnoreCase(status) ? "RECHAZADO" : "PENDIENTE");

        if (citaId == null) {
            if (esPaciente) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita asociada al pago no encontrada.");
            }
            return new VerificacionResult(mapped, cleanId, null, "Estado proveedor: " + status);
        }

        Cita cita = citaRepository.findByIdForUpdate(citaId)
                .or(() -> citaRepository.findById(citaId))
                .orElse(null);
        if (cita == null) {
            if (esPaciente) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada.");
            }
            return new VerificacionResult(mapped, cleanId, citaId, "Estado proveedor: " + status);
        }
        if (esPaciente && (usuarioId == null || !cita.getPaciente().getUsuario().getId().equals(usuarioId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes verificar pagos de otra cuenta.");
        }

        try {
            PagoTransaccion tx = new PagoTransaccion(cita, "MERCADOPAGO_SANDBOX", cleanId, null,
                    mapped, amount, "Estado MP: " + status);
            transaccionRepository.save(tx);
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            return transaccionRepository.findByExternalId(cleanId)
                    .map(e -> new VerificacionResult(e.getEstado(), cleanId, e.getCita().getId(), e.getDetalle()))
                    .orElse(new VerificacionResult(mapped, cleanId, citaId, "Estado proveedor: " + status));
        }

        if ("APROBADO".equals(mapped) && cita.getPago() == null) {
            Pago pago = pagoRepository.save(new Pago("MERCADOPAGO", amount, EstadoPago.PAGADO,
                    cita.getPaciente().getUsuario()));
            cita.confirmarConPago(pago);
            citaRepository.save(cita);
        }
        return new VerificacionResult(mapped, cleanId, citaId, "Estado proveedor: " + status);
    }

    @Transactional
    public VerificacionResult verificarYRegistrarPago(String paymentId) {
        if (!isConfigurado() || paymentId == null || paymentId.isBlank()) {
            return new VerificacionResult("PENDIENTE", paymentId, null, "Integración no configurada o paymentId vacío.");
        }
        return verificarYRegistrarPagoParaUsuario(paymentId, null, "SYSTEM");
    }
}
