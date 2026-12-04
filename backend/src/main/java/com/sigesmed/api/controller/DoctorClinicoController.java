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
        if (in == null || in.citaId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debe indicar la cita asociada a la receta.");
        }
        if (in.items() == null || in.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La receta debe incluir al menos un medicamento.");
        }
        Cita c = obtenerCitaPropia(in.citaId(), doc);
        Receta r = new Receta(c, doc, c.getPaciente(), in.diagnostico(), in.indicacionesGenerales(), in.estado());
        for (ItemInput it : in.items()) {
            Medicamento m = it.medicamentoId() != null ? medRepo.findById(it.medicamentoId()).orElse(null) : null;
            r.addItem(new RecetaItem(m, it.nombreMedicamento(), it.rxcui(), it.dosis(), it.frecuencia(), it.duracion(), it.indicaciones()));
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
        Cita c = citaRepo.findById(citaId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        if (c.getHorario() == null || c.getHorario().getDoctor() == null
                || !c.getHorario().getDoctor().getId().equals(doc.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No puedes acceder a citas de otro médico.");
        }
        return c;
    }
}
