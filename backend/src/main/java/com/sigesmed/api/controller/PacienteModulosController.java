package com.sigesmed.api.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.sigesmed.api.domain.entity.FamiliarPaciente;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.repository.FamiliarPacienteRepository;
import com.sigesmed.api.repository.PacienteRepository;
import com.sigesmed.api.repository.RecetaRepository;
import com.sigesmed.api.security.UsuarioPrincipal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/pacientes")
public class PacienteModulosController {
    private final PacienteRepository pacienteRepo;
    private final FamiliarPacienteRepository famRepo;
    private final RecetaRepository recetaRepo;

    public PacienteModulosController(PacienteRepository pacienteRepo, FamiliarPacienteRepository famRepo, RecetaRepository recetaRepo) {
        this.pacienteRepo = pacienteRepo;
        this.famRepo = famRepo;
        this.recetaRepo = recetaRepo;
    }

    public record FamiliarInput(String dni, String nombres, String apellidos, String parentesco, LocalDate fechaNacimiento) { }

    @GetMapping("/familiares")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarFamiliares(@AuthenticationPrincipal UsuarioPrincipal u) {
        Paciente p = pacienteRepo.findByUsuario_Id(u.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return famRepo.findByPacienteTitular_IdOrderByIdDesc(p.getId()).stream().map(f -> Map.<String, Object>of(
                "id", f.getId(), "dni", f.getDni(), "nombres", f.getNombres(),
                "apellidos", f.getApellidos(), "parentesco", f.getParentesco()
        )).toList();
    }

    @PostMapping("/familiares")
    @Transactional
    public Map<String, Object> agregarFamiliar(@RequestBody FamiliarInput in, @AuthenticationPrincipal UsuarioPrincipal u) {
        Paciente p = pacienteRepo.findByUsuario_Id(u.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (in == null || in.dni() == null || !in.dni().matches("^[0-9]{8}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DNI de 8 dígitos requerido.");
        }
        if (in.nombres() == null || in.nombres().isBlank() || in.nombres().length() > 120
                || in.apellidos() == null || in.apellidos().isBlank() || in.apellidos().length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nombres y apellidos válidos requeridos (máx. 120 caracteres).");
        }
        String parentesco = (in.parentesco() == null || in.parentesco().isBlank()) ? "Familiar" : in.parentesco().trim();
        if (parentesco.length() > 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parentesco excede 60 caracteres.");
        }
        FamiliarPaciente saved = famRepo.save(new FamiliarPaciente(
                p, in.dni(), in.nombres().trim(), in.apellidos().trim(), parentesco, in.fechaNacimiento()));
        return Map.of("id", saved.getId(), "dni", saved.getDni());
    }

    @DeleteMapping("/familiares/{id}")
    @Transactional
    public Map<String, Object> eliminarFamiliar(@PathVariable Long id, @AuthenticationPrincipal UsuarioPrincipal u) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de familiar inválido.");
        }
        Paciente p = pacienteRepo.findByUsuario_Id(u.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        FamiliarPaciente f = famRepo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!f.getPacienteTitular().getId().equals(p.getId())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        famRepo.delete(f);
        return Map.of("ok", true);
    }

    @GetMapping("/recetas")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> misRecetas(@AuthenticationPrincipal UsuarioPrincipal u) {
        Paciente p = pacienteRepo.findByUsuario_Id(u.getId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return recetaRepo.findByPaciente_IdOrderByCreadoEnDesc(p.getId()).stream().map(r -> Map.<String, Object>of(
                "id", r.getId(), "citaId", r.getCita().getId(), "doctor", r.getDoctor().getNombre(),
                "diagnostico", r.getDiagnostico() == null ? "" : r.getDiagnostico(),
                "fecha", r.getCreadoEn().toLocalDate().toString(),
                "items", r.getItems().stream().map(i -> Map.of(
                        "nombre", i.getNombreMedicamento(), "dosis", i.getDosis(),
                        "frecuencia", i.getFrecuencia(), "duracion", i.getDuracion()
                )).toList()
        )).toList();
    }
}
