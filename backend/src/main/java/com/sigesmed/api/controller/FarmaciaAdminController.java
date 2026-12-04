package com.sigesmed.api.controller;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Medicamento;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.MedicamentoRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.service.integracion.DocumentoExportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/administrador")
public class FarmaciaAdminController {
    private final MedicamentoRepository medRepo;
    private final RecetaRepository recetaRepo;
    private final CitaRepository citaRepo;
    private final DocumentoExportService exportService;

    public FarmaciaAdminController(MedicamentoRepository medRepo, RecetaRepository recetaRepo,
            CitaRepository citaRepo, DocumentoExportService exportService) {
        this.medRepo = medRepo;
        this.recetaRepo = recetaRepo;
        this.citaRepo = citaRepo;
        this.exportService = exportService;
    }

    public record MedPayload(String codigo, String rxcui, String nombre, String presentacion,
                             Integer stock, BigDecimal precio, String imagenUrl) { }

    @GetMapping("/medicamentos")
    public List<Medicamento> listarMedicamentos() {
        return medRepo.findAllByOrderByNombreAsc();
    }

    @PostMapping("/medicamentos")
    @Transactional
    public Medicamento crearMedicamento(@RequestBody MedPayload p) {
        if (p.codigo() == null || p.codigo().isBlank() || p.nombre() == null || p.nombre().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Código y nombre son obligatorios.");
        }
        String codigo = p.codigo().trim();
        if (medRepo.findByCodigoIgnoreCase(codigo).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un medicamento con ese código.");
        }
        Medicamento m = new Medicamento(codigo, p.rxcui(), p.nombre().trim(),
                p.presentacion() == null ? "Unidad" : p.presentacion().trim(),
                p.stock(), p.precio(), p.imagenUrl());
        return medRepo.save(m);
    }

    @PutMapping("/medicamentos/{id}")
    @Transactional
    public Medicamento actualizarMedicamento(@PathVariable Long id, @RequestBody MedPayload p) {
        Medicamento m = medRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Medicamento no encontrado."));
        if (p.nombre() != null && !p.nombre().isBlank()) m.setNombre(p.nombre().trim());
        if (p.presentacion() != null && !p.presentacion().isBlank()) m.setPresentacion(p.presentacion().trim());
        if (p.rxcui() != null) m.setRxcui(p.rxcui().trim());
        if (p.stock() != null) m.setStock(p.stock());
        if (p.precio() != null) m.setPrecio(p.precio());
        if (p.imagenUrl() != null) m.setImagenUrl(p.imagenUrl().trim());
        return medRepo.save(m);
    }

    @GetMapping("/recetas-recientes")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> recetasRecientes() {
        return recetaRepo.findTop20ByOrderByCreadoEnDesc().stream().map(r -> Map.<String, Object>of(
                "id", r.getId(),
                "paciente", r.getPaciente().getNombre() + " " + r.getPaciente().getApellidoPaterno(),
                "doctor", r.getDoctor().getNombre(),
                "estado", r.getEstado(),
                "fecha", r.getCreadoEn().toLocalDate().toString()
        )).toList();
    }

    @GetMapping("/reportes/citas.xlsx")
    @Transactional(readOnly = true)
    public ResponseEntity<byte[]> exportarExcel(
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        List<Cita> citas = citaRepo.findAll().stream()
                .filter(c -> desde == null || !c.getHorario().getFecha().isBefore(desde))
                .filter(c -> hasta == null || !c.getHorario().getFecha().isAfter(hasta))
                .toList();
        byte[] bytes = exportService.generarReporteCitasExcel(citas);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"reporte-citas-sigesmed.xlsx\"")
                .body(bytes);
    }

    @GetMapping("/reportes/resumen")
    @Transactional(readOnly = true)
    public Map<String, Object> resumenReportes(
            @RequestParam(required = false) LocalDate desde,
            @RequestParam(required = false) LocalDate hasta) {
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha 'desde' no puede ser posterior a 'hasta'.");
        }
        List<Cita> citas = citaRepo.findAll().stream()
                .filter(c -> desde == null || !c.getHorario().getFecha().isBefore(desde))
                .filter(c -> hasta == null || !c.getHorario().getFecha().isAfter(hasta))
                .toList();
        long atendidas = citas.stream().filter(c -> "ATENDIDA".equals(c.getEstado().name())).count();
        long ausencias = citas.stream().filter(c -> "NO_ASISTIO".equals(c.getEstado().name())).count();
        long servicios = citas.stream().filter(c -> c.getServicioComplementario() != null).count();
        return Map.of("total", citas.size(), "atendidas", atendidas, "ausencias", ausencias, "servicios", servicios);
    }
}
