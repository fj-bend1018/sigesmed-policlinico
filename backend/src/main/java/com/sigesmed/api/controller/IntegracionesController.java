package com.sigesmed.api.controller;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Receta;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.dto.pago.PagoTarjetaRequest;
import com.sigesmed.api.dto.pago.PagoWalletRequest;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.security.UsuarioPrincipal;
import com.sigesmed.api.service.integracion.AsistentePersonalizado;
import com.sigesmed.api.service.integracion.AsistenteService;
import com.sigesmed.api.service.integracion.DniRateLimiter;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import com.sigesmed.api.service.integracion.FeriadosService;
import com.sigesmed.api.service.integracion.MercadoPagoService;
import com.sigesmed.api.service.integracion.ProveedorDni;
import com.sigesmed.api.service.integracion.RxNormService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1")
public class IntegracionesController {
    private final ProveedorDni proveedorDni;
    private final DniRateLimiter dniRateLimiter;
    private final FeriadosService feriadosService;
    private final RxNormService rxNormService;
    private final AsistenteService asistenteService;
    private final MercadoPagoService mercadoPagoService;
    private final DocumentoExportService documentoExportService;
    private final CitaRepository citaRepository;
    private final RecetaRepository recetaRepository;
    private static final ZoneId ZONA_LIMA = ZoneId.of("America/Lima");
    private final DniRateLimiter asistentePublicoLimiter =
            new DniRateLimiter(Clock.systemUTC(), 20, Duration.ofMinutes(1));

    public IntegracionesController(
            ProveedorDni proveedorDni,
            DniRateLimiter dniRateLimiter,
            FeriadosService feriadosService,
            RxNormService rxNormService,
            AsistenteService asistenteService,
            MercadoPagoService mercadoPagoService,
            DocumentoExportService documentoExportService,
            CitaRepository citaRepository,
            RecetaRepository recetaRepository) {
        this.proveedorDni = proveedorDni;
        this.dniRateLimiter = dniRateLimiter;
        this.feriadosService = feriadosService;
        this.rxNormService = rxNormService;
        this.asistenteService = asistenteService;
        this.mercadoPagoService = mercadoPagoService;
        this.documentoExportService = documentoExportService;
        this.citaRepository = citaRepository;
        this.recetaRepository = recetaRepository;
    }

    public record DniPublicResponse(String nombres, String apellidoPaterno, String apellidoMaterno) { }

    @GetMapping("/integraciones/dni/{dni}")
    public DniPublicResponse consultarDni(@PathVariable String dni, HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        String clientIp = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
        if (!dniRateLimiter.allow(clientIp)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Límite de consultas por minuto excedido. Intenta nuevamente más tarde.");
        }
        if (dni == null || !dni.matches("^[0-9]{8}$")) {
            throw new IllegalArgumentException("El DNI debe tener exactamente 8 dígitos numéricos.");
        }
        ProveedorDni.DniLookupResult result = proveedorDni.consultar(dni);
        return new DniPublicResponse(result.nombres(), result.apellidoPaterno(), result.apellidoMaterno());
    }

    @GetMapping("/feriados/{anio}")
    public List<FeriadosService.FeriadoPeru> feriados(@PathVariable int anio) {
        if (anio < 1900 || anio > 2100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Año fuera de rango (1900-2100).");
        }
        return feriadosService.obtenerFeriados(anio);
    }

    @GetMapping("/medicamentos/rxnorm")
    public List<RxNormService.RxNormMatch> buscarRxNorm(@RequestParam(defaultValue = "") String q) {
        if (q.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Búsqueda demasiado extensa.");
        }
        return rxNormService.buscar(q);
    }

    public record AsistenteRequest(String pregunta) { }

    @PostMapping("/asistente/consultar")
    @Transactional(readOnly = true)
    public AsistenteService.AsistenteResponse consultarAsistente(@RequestBody AsistenteRequest req,
            @AuthenticationPrincipal UsuarioPrincipal user) {
        if (req != null && req.pregunta() != null && req.pregunta().length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La consulta excede 2000 caracteres.");
        }
        String pregunta = req != null ? req.pregunta() : "";
        if (user != null && "PACIENTE".equals(user.getRole()) && AsistentePersonalizado.preguntaPorCitas(pregunta)) {
            List<Cita> citas = citaRepository.findProximasByUsuario(
                    user.getId(), EstadoCita.ACTIVAS, LocalDate.now(ZONA_LIMA));
            return new AsistenteService.AsistenteResponse(
                    AsistentePersonalizado.responder(citas), "Tu cuenta SIGESMED", false);
        }
        return asistenteService.consultar(pregunta);
    }

    /** Asistente para visitantes sin sesión: solo información pública y sugerencia de crear cuenta. */
    @GetMapping("/publico/asistente")
    public AsistenteService.AsistenteResponse consultarAsistentePublico(
            @RequestParam(defaultValue = "") String pregunta, HttpServletRequest request) {
        if (pregunta.length() > 300) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La consulta excede 300 caracteres.");
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        String clientIp = (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
        if (!asistentePublicoLimiter.allow(clientIp)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "Demasiadas consultas. Intenta nuevamente en un minuto.");
        }
        return asistenteService.consultarPublico(pregunta);
    }

    @GetMapping("/citas/{id}/ticket.pdf")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> ticketPdf(@PathVariable Long id, @AuthenticationPrincipal UsuarioPrincipal user) {
        Cita cita = citaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        if ("PACIENTE".equals(user.getRole())
                && !cita.getPaciente().getUsuario().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes descargar este ticket.");
        }
        byte[] pdf = documentoExportService.generarTicketCitaPdf(cita);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"ticket-cita-" + id + ".pdf\"")
                .body(pdf);
    }

    @GetMapping("/recetas/{id}/pdf")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> recetaPdf(@PathVariable Long id, @AuthenticationPrincipal UsuarioPrincipal user) {
        Receta receta = recetaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Receta no encontrada."));
        if ("PACIENTE".equals(user.getRole())
                && !receta.getPaciente().getUsuario().getId().equals(user.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes descargar esta receta.");
        }
        if ("DOCTOR".equals(user.getRole())
                && (receta.getDoctor() == null || receta.getDoctor().getUsuario() == null
                        || !receta.getDoctor().getUsuario().getId().equals(user.getId()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes descargar recetas de otro médico.");
        }
        byte[] pdf = documentoExportService.generarRecetaPdf(receta);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"receta-" + id + ".pdf\"")
                .body(pdf);
    }

    @GetMapping("/pagos/mercadopago/configuracion")
    public MercadoPagoService.PaymentConfiguration configuracionPago(@RequestParam Long citaId,
            @AuthenticationPrincipal UsuarioPrincipal user) {
        return mercadoPagoService.configuracionPago(citaId, user.getId());
    }

    @PostMapping("/pagos/mercadopago/tarjeta")
    public MercadoPagoService.PaymentResult pagarConTarjeta(@Valid @RequestBody PagoTarjetaRequest request,
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal UsuarioPrincipal user) {
        return mercadoPagoService.procesarPagoTarjeta(request, user.getId(), idempotencyKey);
    }

    @PostMapping("/pagos/wallet/{metodo}")
    public MercadoPagoService.PaymentResult registrarPagoWallet(@PathVariable String metodo,
            @Valid @RequestBody PagoWalletRequest request,
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal UsuarioPrincipal user) {
        return mercadoPagoService.registrarPagoWallet(request, metodo, user.getId(), idempotencyKey);
    }

    @PostMapping("/pagos/interno/{metodo}")
    public MercadoPagoService.PaymentResult registrarPagoInterno(@PathVariable String metodo,
            @Valid @RequestBody PagoWalletRequest request,
            @RequestHeader("X-Idempotency-Key") String idempotencyKey,
            @AuthenticationPrincipal UsuarioPrincipal user) {
        return mercadoPagoService.registrarPagoInterno(request, metodo, user.getId(), idempotencyKey);
    }

    @GetMapping("/pagos/mercadopago/verificar")
    public MercadoPagoService.VerificacionResult verificarPago(@RequestParam String paymentId,
            @AuthenticationPrincipal UsuarioPrincipal user) {
        if (paymentId == null || paymentId.isBlank() || paymentId.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El identificador de pago no es válido.");
        }
        return mercadoPagoService.verificarYRegistrarPagoParaUsuario(
                paymentId, user != null ? user.getId() : null, user != null ? user.getRole() : "");
    }

    @PostMapping("/pagos/mercadopago/webhook")
    public ResponseEntity<Map<String, Object>> webhookMercadoPago(
            @RequestHeader(value = "x-signature", required = false) String xSignature,
            @RequestHeader(value = "x-request-id", required = false) String xRequestId,
            @RequestParam(value = "data.id", required = false) String dataIdParam,
            @RequestBody(required = false) JsonNode body) {
        String dataId = dataIdParam;
        if ((dataId == null || dataId.isBlank()) && body != null) {
            dataId = body.path("data").path("id").asText("");
        }
        if (!mercadoPagoService.validarFirmaWebhook(xSignature, xRequestId, dataId)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("ok", false, "error", "Firma inválida"));
        }
        if (dataId != null && !dataId.isBlank()) {
            MercadoPagoService.VerificacionResult result = mercadoPagoService.verificarYRegistrarPago(dataId);
            return ResponseEntity.ok(Map.of("ok", true, "estado", result.estado()));
        }
        return ResponseEntity.ok(Map.of("ok", true, "estado", "IGNORADO"));
    }

    @GetMapping("/administrador/integraciones/estado")
    public List<Map<String, Object>> estadoIntegraciones() {
        List<Map<String, Object>> list = new java.util.ArrayList<>();
        list.add(item("RENIEC", "Identidad", proveedorDni.isConfigurado(), "Consulta DNI en recepción, médico y administración."));
        list.add(item("Mercado Pago", "Pagos", mercadoPagoService.isConfigurado(), "Tarjeta tokenizada, webhook con firma y conciliación."));
        list.add(item("Google Calendar", "Calendario", true, "Plantilla de evento de Google Calendar con fecha, hora y sede."));
        list.add(item("Google Maps", "Ubicación", true, "Mapa interactivo oficial de la sede San Gregorio, Ate (-12.02867, -76.90480)."));
        list.add(item("Ticket PDF + QR", "Documentos", true, "Generación OpenPDF + ZXing QR para citas y recetas."));
        list.add(item("Gemini + FAQ", "Asistencia", asistenteService.isConfigurado(), "Asistente IA con respaldo automático en FAQ local."));
        list.add(item("Nager.Date", "Feriados", true, "Feriados oficiales de Perú para horarios y reservas."));
        list.add(item("RxNorm", "Farmacia", true, "Catálogo normalizado de medicamentos NIH/NLM."));
        return list;
    }

    private Map<String, Object> item(String nombre, String categoria, boolean activo, String detalle) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("nombre", nombre);
        map.put("categoria", categoria);
        map.put("activo", activo);
        map.put("detalle", detalle);
        return map;
    }
}
