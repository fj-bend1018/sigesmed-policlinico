package com.sigesmed.api.service.integracion;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import tools.jackson.databind.JsonNode;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.EstadoPago;
import com.sigesmed.api.dto.pago.PagoTarjetaRequest;
import com.sigesmed.api.dto.pago.PagoWalletRequest;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.PagoRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class MercadoPagoService {
    private static final Logger log = LoggerFactory.getLogger(MercadoPagoService.class);
    private static final Set<String> WEBHOOK_HOSTS = Set.of(
            "sigesmed-policlinico.onrender.com", "localhost", "127.0.0.1");
    public record VerificacionResult(String estado, String paymentId, Long citaId, String detalle) { }
    public record PaymentConfiguration(boolean tarjetaDisponible, String publicKey, BigDecimal monto) { }
    public record PaymentResult(String estado, String paymentId, Long citaId, BigDecimal monto, String mensaje) { }

    /** Proveedor registrado en pago_transaccion para los medios sin proveedor externo. */
    public static final String PROVEEDOR_INTERNO = "PASARELA_INTERNA";

    private static final long MAX_WEBHOOK_SKEW_SECONDS = 300L;

    private final String accessToken;
    private final String webhookSecret;
    private final boolean permitirWebhookSinFirma;
    private final String notificationUrl;
    private final String publicKey;
    private final BigDecimal tarifaConsulta;
    private final BigDecimal tarifaServicio;
    private final Clock clock;
    private final CitaRepository citaRepository;
    private final PagoRepository pagoRepository;
    private final PagoTransaccionRepository transaccionRepository;
    private final RestClient restClient;

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, false, "", "", new BigDecimal("40.00"),
                new BigDecimal("35.00"), Clock.systemUTC(), citaRepository, pagoRepository, transaccionRepository);
    }

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            boolean permitirWebhookSinFirma,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, permitirWebhookSinFirma, "", "", new BigDecimal("40.00"),
                new BigDecimal("35.00"), Clock.systemUTC(), citaRepository, pagoRepository, transaccionRepository);
    }

    @Autowired
    public MercadoPagoService(
            @Value("${sigesmed.mercadopago.access-token:}") String accessToken,
            @Value("${sigesmed.mercadopago.webhook-secret:}") String webhookSecret,
            @Value("${sigesmed.mp.permitir-webhook-sin-firma:false}") boolean permitirWebhookSinFirma,
            @Value("${sigesmed.mp.notification-url:}") String notificationUrl,
            @Value("${sigesmed.mercadopago.public-key:}") String publicKey,
            @Value("${sigesmed.pagos.tarifa-consulta:40.00}") BigDecimal tarifaConsulta,
            @Value("${sigesmed.pagos.tarifa-servicio-complementario:35.00}") BigDecimal tarifaServicio,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this(accessToken, webhookSecret, permitirWebhookSinFirma, notificationUrl, publicKey, tarifaConsulta, tarifaServicio,
                Clock.systemUTC(), citaRepository, pagoRepository, transaccionRepository);
    }

    public MercadoPagoService(
            String accessToken,
            String webhookSecret,
            boolean permitirWebhookSinFirma,
            String notificationUrl,
            String publicKey,
            BigDecimal tarifaConsulta,
            BigDecimal tarifaServicio,
            Clock clock,
            CitaRepository citaRepository,
            PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository) {
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        this.permitirWebhookSinFirma = permitirWebhookSinFirma;
        this.notificationUrl = notificationUrl == null ? "" : notificationUrl.trim();
        this.publicKey = publicKey == null ? "" : publicKey.trim();
        this.tarifaConsulta = tarifaConsulta == null ? new BigDecimal("40.00") : tarifaConsulta;
        this.tarifaServicio = tarifaServicio == null ? new BigDecimal("35.00") : tarifaServicio;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.citaRepository = citaRepository;
        this.pagoRepository = pagoRepository;
        this.transaccionRepository = transaccionRepository;
        JdkClientHttpRequestFactory rf = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofMillis(4500)).build());
        rf.setReadTimeout(Duration.ofSeconds(30));
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    public boolean isConfigurado() {
        return !accessToken.isBlank();
    }

    @Transactional(readOnly = true)
    public PaymentConfiguration configuracionPago(Long citaId, Long usuarioId) {
        Cita cita = citaRepository.findById(citaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        validarTitular(cita, usuarioId);
        boolean enabled = tarjetaHabilitada();
        return new PaymentConfiguration(enabled, enabled ? publicKey : "", montoDe(cita));
    }

    @Transactional
    public PaymentResult procesarPagoTarjeta(PagoTarjetaRequest request, Long usuarioId, String idempotencyKey) {
        if (request == null || request.citaId() == null || request.citaId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar una cita válida.");
        }
        String key = validarIdempotencyKey(idempotencyKey);
        if (request.token() == null || request.token().isBlank() || request.token().length() > 120
                || request.paymentMethodId() == null || !request.paymentMethodId().matches("[A-Za-z0-9_-]{2,50}")
                || request.cuotas() < 1 || request.cuotas() > 12) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisa los datos del medio de pago.");
        }
        if (!tarjetaHabilitada()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El medio de pago no está habilitado en este momento.");
        }

        Cita cita = citaRepository.findByIdForUpdate(request.citaId())
                .or(() -> citaRepository.findById(request.citaId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        validarTitular(cita, usuarioId);
        BigDecimal importe = montoDe(cita);

        PagoTransaccion existente = transaccionRepository.findByIdempotencyKey(key).orElse(null);
        if (existente != null) {
            validarMismaSolicitud(existente, cita, usuarioId);
            if (!"MERCADOPAGO_TARJETA".equals(existente.getProveedor())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave ya fue usada para otro medio de pago.");
            }
            if (existente.getExternalId() != null && !existente.getExternalId().isBlank()) {
                return new PaymentResult(existente.getEstado(), existente.getExternalId(), cita.getId(),
                        existente.getMonto(), mensajeEstadoTarjeta(existente.getEstado()));
            }
            if ("RECHAZADO".equals(existente.getEstado())) {
                return new PaymentResult("RECHAZADO", null, cita.getId(), existente.getMonto(),
                        mensajeEstadoTarjeta("RECHAZADO"));
            }
        } else {
            validarCitaPendiente(cita);
            if (tienePagoPendiente(cita.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Ya hay un pago pendiente para esta cita.");
            }
            existente = transaccionRepository.saveAndFlush(new PagoTransaccion(cita, "MERCADOPAGO_TARJETA",
                    null, "PENDIENTE", importe, "Solicitud de pago en proceso.", key));
        }

        if (cita.getPago() != null || cita.getEstado() == EstadoCita.CONFIRMADA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cita ya tiene un pago confirmado.");
        }
        Map<String, Object> payer = new LinkedHashMap<>();
        payer.put("email", cita.getPaciente().getCorreo());
        payer.put("first_name", cita.getPaciente().getNombre());
        payer.put("last_name", cita.getPaciente().getApellidoPaterno());
        payer.put("identification", Map.of("type", "DNI", "number", cita.getPaciente().getDni()));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("token", request.token());
        body.put("transaction_amount", importe);
        body.put("description", "Cita SIGESMED #" + cita.getId());
        body.put("installments", request.cuotas());
        body.put("payment_method_id", request.paymentMethodId());
        body.put("external_reference", String.valueOf(cita.getId()));
        body.put("notification_url", validarNotificationUrl(notificationUrl));
        body.put("payer", payer);

        JsonNode response;
        try {
            response = restClient.post()
                    .uri("https://api.mercadopago.com/v1/payments")
                    .header("Authorization", "Bearer " + accessToken)
                    .header("X-Idempotency-Key", key)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException ex) {
            log.warn("Mercado Pago rechazó el pago de la cita {}: HTTP {} - {}", cita.getId(),
                    ex.getStatusCode().value(), resumenErrorProveedor(ex));
            existente.setEstado("RECHAZADO");
            existente.setDetalle("El proveedor rechazó la solicitud de pago.");
            transaccionRepository.save(existente);
            return new PaymentResult("RECHAZADO", null, cita.getId(), importe,
                    "No se pudo procesar el pago. Revisa los datos e inténtalo nuevamente.");
        } catch (ResourceAccessException ex) {
            log.warn("Sin respuesta de Mercado Pago para la cita {}: {}", cita.getId(), ex.getMessage());
            existente.setDetalle("No se recibió respuesta del proveedor; la solicitud conserva su clave de idempotencia.");
            transaccionRepository.save(existente);
            return new PaymentResult("PENDIENTE", null, cita.getId(), importe,
                    "El pago sigue en proceso. Vuelve a consultar el estado antes de intentarlo nuevamente.");
        }
        if (response == null || response.path("id").asText("").isBlank()) {
            existente.setDetalle("La respuesta del proveedor no incluyó un identificador de pago.");
            transaccionRepository.save(existente);
            return new PaymentResult("PENDIENTE", null, cita.getId(), importe,
                    "El pago sigue en proceso. Vuelve a consultar el estado antes de intentarlo nuevamente.");
        }
        String paymentId = response.path("id").asText();
        String externalReference = response.path("external_reference").asText("");
        BigDecimal returnedAmount = response.path("transaction_amount").decimalValue();
        if (!String.valueOf(cita.getId()).equals(externalReference) || returnedAmount.compareTo(importe) != 0) {
            existente.setExternalId(paymentId);
            existente.setEstado("OBSERVADO");
            existente.setDetalle("La respuesta del proveedor no coincide con la cita o el importe registrados.");
            transaccionRepository.save(existente);
            return new PaymentResult("OBSERVADO", paymentId, cita.getId(), importe,
                    "No pudimos validar la respuesta del pago. Contacta con recepción.");
        }
        String providerStatus = response.path("status").asText("pending");
        String state;
        String detalle = "Estado informado por Mercado Pago: " + providerStatus + ".";
        if ("approved".equalsIgnoreCase(providerStatus)) {
            // La respuesta de POST /v1/payments llega directo de la API de Mercado Pago, autenticada con
            // nuestro token y ya contrastada con la cita y el importe: es una fuente confiable.
            // El webhook queda como respaldo idempotente para los pagos que cambian de estado después.
            if (cita.getPago() == null && cita.getEstado() == EstadoCita.RESERVADA) {
                Pago pago = pagoRepository.save(new Pago("MERCADOPAGO", importe, EstadoPago.PAGADO,
                        cita.getPaciente().getUsuario()));
                cita.confirmarConPago(pago);
                citaRepository.save(cita);
                state = "APROBADO";
                detalle = "Pago aprobado por Mercado Pago; cita confirmada.";
            } else {
                state = "OBSERVADO";
                detalle = "Pago aprobado, pero la cita cambió de estado; se requiere revisión de recepción.";
            }
        } else if ("rejected".equalsIgnoreCase(providerStatus) || "cancelled".equalsIgnoreCase(providerStatus)) {
            state = "RECHAZADO";
        } else {
            state = "PENDIENTE";
        }
        existente.setExternalId(paymentId);
        existente.setEstado(state);
        existente.setDetalle(detalle);
        transaccionRepository.save(existente);
        return new PaymentResult(state, paymentId, cita.getId(), importe, mensajeEstadoTarjeta(state));
    }

    private static String resumenErrorProveedor(HttpClientErrorException ex) {
        String body = ex.getResponseBodyAsString();
        if (body == null || body.isBlank()) {
            return "sin detalle";
        }
        String limpio = body.replaceAll("\\d{8,}", "***").replaceAll("\\s+", " ").trim();
        return limpio.length() > 600 ? limpio.substring(0, 600) + "..." : limpio;
    }

    @Transactional
    public PaymentResult registrarPagoWallet(PagoWalletRequest request, String metodo, Long usuarioId,
            String idempotencyKey) {
        if (request == null || request.citaId() == null || request.citaId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar una cita válida.");
        }
        String method = metodo == null ? "" : metodo.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("YAPE", "PLIN").contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El medio de pago no es válido.");
        }
        if ("YAPE".equals(method) && (!request.celularValido() || !request.codigoOperacionValido())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ingresa un celular de 9 dígitos y un código de operación de 6 dígitos.");
        }
        String key = validarIdempotencyKey(idempotencyKey);
        Cita cita = citaRepository.findByIdForUpdate(request.citaId())
                .or(() -> citaRepository.findById(request.citaId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        validarTitular(cita, usuarioId);
        validarCitaPendiente(cita);
        PagoTransaccion existente = transaccionRepository.findByIdempotencyKey(key).orElse(null);
        if (existente != null) {
            validarMismaSolicitud(existente, cita, usuarioId);
            if (!method.equals(existente.getProveedor())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave ya fue usada para otro medio de pago.");
            }
            return new PaymentResult(existente.getEstado(), null, cita.getId(), existente.getMonto(),
                    mensajeEstadoWallet(existente.getEstado()));
        }
        if (tienePagoPendiente(cita.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta cita ya tiene un pago pendiente de verificación.");
        }
        BigDecimal importe = montoDe(cita);
        String detail = "YAPE".equals(method) && request.celularValido()
                ? "Pendiente de verificación en caja; celular terminado en " + request.celular().substring(5) + "."
                : "Pendiente de verificación en caja.";
        transaccionRepository.saveAndFlush(new PagoTransaccion(cita, method, null,
                "PENDIENTE_VERIFICACION", importe, detail, key));
        return new PaymentResult("PENDIENTE_VERIFICACION", null, cita.getId(), importe,
                mensajeEstadoWallet("PENDIENTE_VERIFICACION"));
    }

    /**
     * Pasarela interna de SIGESMED para tarjeta, Yape y Plin: no existe un proveedor externo que valide
     * estos medios, así que el sistema solo comprueba el formato y registra el pago como aprobado.
     * No se recibe ni se guarda ningún dato de tarjeta; la transacción queda marcada como
     * {@value #PROVEEDOR_INTERNO} para no mezclarla con los cobros reales de Mercado Pago.
     */
    @Transactional
    public PaymentResult registrarPagoInterno(PagoWalletRequest request, String metodo, Long usuarioId,
            String idempotencyKey) {
        if (request == null || request.citaId() == null || request.citaId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar una cita válida.");
        }
        String method = metodo == null ? "" : metodo.trim().toUpperCase(Locale.ROOT);
        if (!Set.of("TARJETA", "YAPE", "PLIN").contains(method)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El medio de pago no es válido.");
        }
        boolean billetera = "YAPE".equals(method);
        if (billetera && (!request.celularValido() || !request.codigoOperacionValido())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ingresa un celular de 9 dígitos y un código de operación de 6 dígitos.");
        }
        String key = validarIdempotencyKey(idempotencyKey);
        Cita cita = citaRepository.findByIdForUpdate(request.citaId())
                .or(() -> citaRepository.findById(request.citaId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        validarTitular(cita, usuarioId);
        PagoTransaccion existente = transaccionRepository.findByIdempotencyKey(key).orElse(null);
        if (existente != null) {
            validarMismaSolicitud(existente, cita, usuarioId);
            if (!PROVEEDOR_INTERNO.equals(existente.getProveedor())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave ya fue usada para otro medio de pago.");
            }
            return new PaymentResult(existente.getEstado(), null, cita.getId(), existente.getMonto(),
                    mensajeEstadoInterno(existente.getEstado()));
        }
        validarCitaPendiente(cita);
        if (tienePagoPendiente(cita.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esta cita ya tiene un pago pendiente.");
        }
        BigDecimal importe = montoDe(cita);
        String detalle = "Pasarela interna (" + method + "); no se realizó ningún cobro real"
                + (billetera ? "; celular terminado en " + request.celular().substring(5) + "." : ".");
        Pago pago = pagoRepository.save(new Pago(method, importe, EstadoPago.PAGADO,
                cita.getPaciente().getUsuario()));
        cita.confirmarConPago(pago);
        citaRepository.save(cita);
        transaccionRepository.saveAndFlush(new PagoTransaccion(cita, PROVEEDOR_INTERNO, null,
                "APROBADO", importe, detalle, key));
        return new PaymentResult("APROBADO", null, cita.getId(), importe, mensajeEstadoInterno("APROBADO"));
    }

    private BigDecimal montoDe(Cita cita) {
        BigDecimal monto = cita.getServicioComplementario() != null ? tarifaServicio : tarifaConsulta;
        if (monto.signum() <= 0 || monto.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La tarifa de esta atención no está disponible.");
        }
        return monto;
    }

    private boolean tarjetaHabilitada() {
        if (!isConfigurado() || publicKey.isBlank() || notificationUrl.isBlank()) return false;
        try {
            validarNotificationUrl(notificationUrl);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private boolean tienePagoPendiente(Long citaId) {
        return transaccionRepository.findByCita_IdOrderByCreadoEnDesc(citaId).stream()
                .anyMatch(tx -> Set.of("PENDIENTE", "PENDIENTE_WEBHOOK", "PENDIENTE_VERIFICACION", "OBSERVADO")
                        .contains(tx.getEstado()));
    }

    private void validarTitular(Cita cita, Long usuarioId) {
        if (usuarioId == null || cita.getPaciente().getUsuario() == null
                || !usuarioId.equals(cita.getPaciente().getUsuario().getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo el titular puede gestionar este pago.");
        }
    }

    private void validarCitaPendiente(Cita cita) {
        if (cita.getPago() != null || cita.getEstado() != EstadoCita.RESERVADA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cita ya no está disponible para registrar un pago.");
        }
    }

    private void validarMismaSolicitud(PagoTransaccion existente, Cita cita, Long usuarioId) {
        if (!existente.getCita().getId().equals(cita.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de pago ya fue utilizada.");
        }
        validarTitular(existente.getCita(), usuarioId);
    }

    private static String validarIdempotencyKey(String value) {
        if (value == null || value.length() != 36) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La solicitud de pago no es válida.");
        }
        try {
            return UUID.fromString(value).toString();
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La solicitud de pago no es válida.");
        }
    }

    private static String mensajeEstadoTarjeta(String estado) {
        return switch (estado) {
            case "RECHAZADO" -> "No se pudo procesar el pago. Revisa los datos o utiliza otro medio.";
            case "APROBADO" -> "Pago aprobado. La cita ya está confirmada.";
            case "PENDIENTE_WEBHOOK", "PENDIENTE" -> "Pago enviado. La cita se confirmará cuando recibamos la notificación del proveedor.";
            default -> "El estado del pago requiere revisión de recepción.";
        };
    }

    private static String mensajeEstadoInterno(String estado) {
        return "APROBADO".equals(estado)
                ? "Pago registrado. Tu cita ya está confirmada."
                : "El pago está en revisión de recepción.";
    }

    private static String mensajeEstadoWallet(String estado) {
        return "PENDIENTE_VERIFICACION".equals(estado)
                ? "Pago registrado. Recepción verificará tu pago y confirmará tu cita."
                : "El pago está en revisión de recepción.";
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
                || !WEBHOOK_HOSTS.contains(uri.getHost().toLowerCase(Locale.ROOT))
                || uri.getUserInfo() != null
                || uri.getRawFragment() != null
                || uri.getRawQuery() != null
                || !"/api/v1/pagos/mercadopago/webhook".equals(uri.getPath())) {
            throw new IllegalArgumentException("La URL de notificación debe ser HTTPS y apuntar al webhook de SIGESMED.");
        }
        return uri.toString();
    }

    public VerificacionResult verificarYRegistrarPagoParaUsuario(String paymentId, Long usuarioId, String role) {
        if (paymentId == null || paymentId.isBlank() || paymentId.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "paymentId inválido.");
        }
        String cleanId = paymentId.trim();
        PagoTransaccion existing = transaccionRepository.findByExternalId(cleanId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Aún no hay una notificación del pago para esta cita."));
        if ("PACIENTE".equals(role)
                && (usuarioId == null || !existing.getCita().getPaciente().getUsuario().getId().equals(usuarioId))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes consultar pagos de otra cuenta.");
        }
        return new VerificacionResult(existing.getEstado(), cleanId, existing.getCita().getId(), existing.getDetalle());
    }

    @Transactional
    public VerificacionResult verificarYRegistrarPago(String paymentId) {
        if (!isConfigurado() || paymentId == null || paymentId.isBlank()) {
            return new VerificacionResult("PENDIENTE", paymentId, null, "Integración no configurada o paymentId vacío.");
        }
        String cleanId = paymentId.trim();
        if (cleanId.length() > 120) {
            return new VerificacionResult("IGNORADO", "", null, "Identificador de pago fuera de rango.");
        }
        PagoTransaccion known = transaccionRepository.findByExternalId(cleanId).orElse(null);
        if (known != null && !"MERCADOPAGO_TARJETA".equals(known.getProveedor())) {
            log.info("Se ignoró una notificación asociada a un medio de pago sin proveedor Mercado Pago.");
            return new VerificacionResult("IGNORADO", cleanId, known.getCita().getId(),
                    "La notificación no corresponde a un pago con tarjeta de Mercado Pago.");
        }
        if (known != null && "APROBADO".equals(known.getEstado())) {
            return new VerificacionResult("APROBADO", cleanId, known.getCita().getId(), known.getDetalle());
        }
        final JsonNode pay;
        try {
            pay = restClient.get()
                    .uri("https://api.mercadopago.com/v1/payments/{id}", cleanId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound ex) {
            log.info("Mercado Pago devolvió 404 al consultar el pago; notificación ignorada.");
            return new VerificacionResult("NO_ENCONTRADO", cleanId, null,
                    "El proveedor no encontró el pago; no se registraron cambios.");
        } catch (HttpClientErrorException ex) {
            log.info("Mercado Pago rechazó la consulta del pago (HTTP {}); notificación ignorada.", ex.getStatusCode().value());
            return new VerificacionResult("IGNORADO", cleanId, null,
                    "El proveedor no aceptó el identificador del pago; no se registraron cambios.");
        } catch (ResourceAccessException | HttpServerErrorException ex) {
            return new VerificacionResult("PENDIENTE", cleanId, known == null ? null : known.getCita().getId(),
                    "No se pudo consultar el pago; Mercado Pago puede volver a notificarlo.");
        } catch (RestClientException ex) {
            log.warn("Respuesta inesperada de Mercado Pago al consultar un pago: {}", ex.getClass().getSimpleName());
            return new VerificacionResult("PENDIENTE", cleanId, null,
                    "Respuesta inesperada del proveedor; Mercado Pago puede volver a notificarlo.");
        }
        if (pay == null) {
            return new VerificacionResult("PENDIENTE", cleanId, null, "El proveedor no devolvió información del pago.");
        }
        String extRef = pay.path("external_reference").asText("");
        if (!extRef.matches("^[0-9]{1,18}$")) {
            return new VerificacionResult("IGNORADO", cleanId, null,
                    "El pago no referencia una cita SIGESMED.");
        }
        Long citaId = Long.valueOf(extRef);
        Cita cita = citaRepository.findByIdForUpdate(citaId).or(() -> citaRepository.findById(citaId)).orElse(null);
        if (cita == null) {
            return new VerificacionResult("NO_ENCONTRADO", cleanId, citaId, "La cita asociada no existe.");
        }
        PagoTransaccion tx = transaccionRepository.findByExternalId(cleanId)
                .orElseGet(() -> transaccionRepository.findByCita_IdOrderByCreadoEnDesc(citaId).stream()
                        .filter(row -> "MERCADOPAGO_TARJETA".equals(row.getProveedor())
                                && (row.getExternalId() == null || row.getExternalId().isBlank()))
                        .findFirst().orElse(null));
        if (tx == null || !tx.getCita().getId().equals(citaId)
                || !"MERCADOPAGO_TARJETA".equals(tx.getProveedor())) {
            log.warn("Se recibió una notificación de pago sin una solicitud SIGESMED asociada.");
            return new VerificacionResult("IGNORADO", cleanId, citaId,
                    "No existe una solicitud de pago SIGESMED asociada.");
        }
        if ("APROBADO".equals(tx.getEstado()) && cleanId.equals(tx.getExternalId())) {
            return new VerificacionResult("APROBADO", cleanId, citaId, tx.getDetalle());
        }
        String currency = pay.path("currency_id").asText("PEN");
        BigDecimal amount = pay.path("transaction_amount").decimalValue();
        if (!"PEN".equalsIgnoreCase(currency) || amount.compareTo(tx.getMonto()) != 0) {
            tx.setExternalId(cleanId);
            tx.setEstado("OBSERVADO");
            tx.setDetalle("El importe o la moneda notificados no coinciden con el registro.");
            transaccionRepository.save(tx);
            return new VerificacionResult("OBSERVADO", cleanId, citaId,
                    "El importe o la moneda notificados no coinciden con el registro.");
        }
        String providerStatus = pay.path("status").asText("pending");
        String mapped = "approved".equalsIgnoreCase(providerStatus) ? "APROBADO"
                : (("rejected".equalsIgnoreCase(providerStatus) || "cancelled".equalsIgnoreCase(providerStatus))
                        ? "RECHAZADO" : "PENDIENTE");
        if ("APROBADO".equals(mapped)) {
            if (cita.getPago() != null || cita.getEstado() != EstadoCita.RESERVADA) {
                tx.setEstado("OBSERVADO");
                tx.setDetalle("La cita ya tiene otro pago o cambió de estado; se requiere revisión de recepción.");
                transaccionRepository.save(tx);
                return new VerificacionResult("OBSERVADO", cleanId, citaId, tx.getDetalle());
            }
            if (cita.getPago() == null) {
                Pago pago = pagoRepository.save(new Pago("MERCADOPAGO", tx.getMonto(), EstadoPago.PAGADO,
                        cita.getPaciente().getUsuario()));
                cita.confirmarConPago(pago);
                citaRepository.save(cita);
            }
        }
        tx.setExternalId(cleanId);
        tx.setEstado(mapped);
        tx.setDetalle("Estado del pago confirmado por webhook: " + providerStatus + ".");
        transaccionRepository.save(tx);
        return new VerificacionResult(mapped, cleanId, citaId, tx.getDetalle());
    }
}
