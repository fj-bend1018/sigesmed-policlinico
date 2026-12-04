package com.sigesmed.api.controller;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import com.sigesmed.api.domain.entity.*;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.repository.*;
import com.sigesmed.api.security.UsuarioPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/doctor")
public class DoctorClinicoController {
    private final ConsultaClinicaRepository consultaRepo;
    private final RecetaRepository recetaRepo;
    private final MedicamentoRepository medRepo;
    private final CitaRepository citaRepo;
    private final DoctorRepository doctorRepo;

    public DoctorClinicoController(ConsultaClinicaRepository consultaRepo, RecetaRepository recetaRepo,
            MedicamentoRepository medRepo, CitaRepository citaRepo, DoctorRepository doctorRepo) {
        this.consultaRepo = consultaRepo;
        this.recetaRepo = recetaRepo;
        this.medRepo = medRepo;
        this.citaRepo = citaRepo;
        this.doctorRepo = doctorRepo;
    }

    public record FichaInput(String motivoConsulta, String notasClinicas, String diagnostico, boolean finalizar) { }
    public record ItemInput(Long medicamentoId, String nombreMedicamento, String rxcui, String dosis, String frecuencia, String duracion, String indicaciones) { }
    public record RecetaInput(Long citaId, String diagnostico, String indicacionesGenerales, String estado, List<ItemInput> items) { }

    @GetMapping("/consultas/{citaId}")
    @Transactional(readOnly = true)
    public Map<String, Object> verFicha(@PathVariable Long citaId, @AuthenticationPrincipal UsuarioPrincipal u) {
        Doctor doc = obtenerDoctorAutenticado(u);
        Cita c = obtenerCitaPropia(citaId, doc);
        ConsultaClinica f = consultaRepo.findByCita_Id(citaId).orElse(null);
        return Map.of(
                "citaId", c.getId(),
                "paciente", c.getPaciente().getNombre() + " " + c.getPaciente().getApellidoPaterno(),
                "dni", c.getPaciente().getDni(),
                "motivoConsulta", f != null && f.getMotivoConsulta() != null ? f.getMotivoConsulta() : "",
                "notasClinicas", f != null && f.getNotasClinicas() != null ? f.getNotasClinicas() : "",
                "diagnostico", f != null && f.getDiagnostico() != null ? f.getDiagnostico() : "",
                "finalizada", f != null && f.isFinalizada()
        );
    }

    @PutMapping("/consultas/{citaId}")
    @Transactional
    public Map<String, Object> guardarFicha(@PathVariable Long citaId, @RequestBody FichaInput in,
            @AuthenticationPrincipal UsuarioPrincipal u) {
        Doctor doc = obtenerDoctorAutenticado(u);
        if (in == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El cuerpo de la consulta es obligatorio.");
        }
        validarLongitud("motivoConsulta", in.motivoConsulta(), 300);
        validarLongitud("diagnostico", in.diagnostico(), 300);
        validarLongitud("notasClinicas", in.notasClinicas(), 5000);
        Cita c = obtenerCitaPropia(citaId, doc);
        ConsultaClinica f = consultaRepo.findByCita_Id(citaId).orElseGet(() -> new ConsultaClinica(c));
        f.setMotivoConsulta(in.motivoConsulta());
        f.setNotasClinicas(in.notasClinicas());
        f.setDiagnostico(in.diagnostico());
        f.setFinalizada(in.finalizar());
        f.setActualizadoEn(OffsetDateTime.now());
        consultaRepo.save(f);
        if (in.finalizar()) {
            c.setEstado(EstadoCita.ATENDIDA);
            citaRepo.save(c);
        }
        return Map.of("citaId", c.getId(), "finalizada", f.isFinalizada());
    }

    @GetMapping("/medicamentos-stock")
    public List<Medicamento> stockPoli() {
        return medRepo.findAllByOrderByNombreAsc();
    }

    @PostMapping("/recetas")
    @Transactional
    public Map<String, Object> emitir(@RequestBody RecetaInput in, @AuthenticationPrincipal UsuarioPrincipal u) {
        Doctor doc = obtenerDoctorAutenticado(u);
        if (in == null || in.citaId() == null || in.citaId() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar una cita válida asociada a la receta.");
        }
        if (in.items() == null || in.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La receta debe incluir al menos un medicamento.");
        }
        validarLongitud("diagnostico", in.diagnostico(), 300);
        validarLongitud("indicacionesGenerales", in.indicacionesGenerales(), 4000);
        if (in.estado() != null && !in.estado().isBlank()
                && !List.of("BORRADOR", "EMITIDA").contains(in.estado().trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado de receta no válido.");
        }
        for (ItemInput it : in.items()) {
            if (it == null
                    || it.nombreMedicamento() == null || it.nombreMedicamento().isBlank()
                    || it.dosis() == null || it.dosis().isBlank()
                    || it.frecuencia() == null || it.frecuencia().isBlank()
                    || it.duracion() == null || it.duracion().isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Cada ítem debe incluir nombre, dosis, frecuencia y duración.");
            }
            validarLongitud("nombreMedicamento", it.nombreMedicamento(), 180);
            validarLongitud("rxcui", it.rxcui(), 40);
            validarLongitud("dosis", it.dosis(), 80);
            validarLongitud("frecuencia", it.frecuencia(), 80);
            validarLongitud("duracion", it.duracion(), 80);
            validarLongitud("indicaciones", it.indicaciones(), 300);
        }
        Cita c = obtenerCitaPropia(in.citaId(), doc);
        String estadoFinal = (in.estado() == null || in.estado().isBlank()) ? "EMITIDA" : in.estado().trim();
        String firmaNueva = construirFirmaInput(estadoFinal, in.diagnostico(), in.indicacionesGenerales(), in.items());
        boolean duplicada = recetaRepo.findByCita_IdOrderByCreadoEnDesc(c.getId()).stream()
                .anyMatch(ex -> construirFirmaEntidad(ex).equals(firmaNueva));
        if (duplicada) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe una receta idéntica registrada para esta cita.");
        }
        Receta r = new Receta(c, doc, c.getPaciente(), in.diagnostico(), in.indicacionesGenerales(), estadoFinal);
        for (ItemInput it : in.items()) {
            Medicamento m = it.medicamentoId() != null ? medRepo.findById(it.medicamentoId()).orElse(null) : null;
            r.addItem(new RecetaItem(m, it.nombreMedicamento().trim(), it.rxcui(),
                    it.dosis().trim(), it.frecuencia().trim(), it.duracion().trim(), it.indicaciones()));
        }
        Receta saved = recetaRepo.save(r);
        return Map.of("id", saved.getId(), "estado", saved.getEstado());
    }

    private Doctor obtenerDoctorAutenticado(UsuarioPrincipal u) {
        if (u == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Acceso denegado.");
        }
        return doctorRepo.findByUsuario_Id(u.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Perfil de médico no vinculado."));
    }

    private Cita obtenerCitaPropia(Long citaId, Doctor doc) {
        if (citaId == null || citaId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de cita inválido.");
        }
        Cita c = citaRepo.findById(citaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        if (c.getHorario() == null || c.getHorario().getDoctor() == null
                || !c.getHorario().getDoctor().getId().equals(doc.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes acceder a citas de otro médico.");
        }
        return c;
    }

    private void validarLongitud(String campo, String valor, int max) {
        if (valor != null && valor.length() > max) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El campo '" + campo + "' excede el máximo de " + max + " caracteres.");
        }
    }

    private String norm(String value) {
        return value == null ? "" : value.trim().toLowerCase();
    }

    private String construirFirmaInput(String estado, String diagnostico, String indicaciones, List<ItemInput> items) {
        String itemsKey = items.stream()
                .map(it -> norm(it.nombreMedicamento()) + "|" + norm(it.dosis()) + "|"
                        + norm(it.frecuencia()) + "|" + norm(it.duracion()) + "|" + norm(it.indicaciones()))
                .sorted()
                .reduce((a, b) -> a + ";" + b)
                .orElse("");
        return norm(estado) + "::" + norm(diagnostico) + "::" + norm(indicaciones) + "::" + itemsKey;
    }

    private String construirFirmaEntidad(Receta r) {
        String itemsKey = r.getItems().stream()
                .map(it -> norm(it.getNombreMedicamento()) + "|" + norm(it.getDosis()) + "|"
                        + norm(it.getFrecuencia()) + "|" + norm(it.getDuracion()) + "|" + norm(it.getIndicaciones()))
                .sorted()
                .reduce((a, b) -> a + ";" + b)
                .orElse("");
        return norm(r.getEstado()) + "::" + norm(r.getDiagnostico()) + "::" + norm(r.getIndicacionesGenerales()) + "::" + itemsKey;
    }
}
