package com.sigesmed.api.repository;

import java.util.List;

import com.sigesmed.api.domain.entity.Receta;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecetaRepository extends JpaRepository<Receta, Long> {
    @EntityGraph(attributePaths = {"items"})
    List<Receta> findByCita_IdOrderByCreadoEnDesc(Long citaId);

    @EntityGraph(attributePaths = {"cita", "doctor", "items"})
    List<Receta> findByPaciente_IdOrderByCreadoEnDesc(Long pacienteId);

    @EntityGraph(attributePaths = {"cita", "paciente", "items"})
    List<Receta> findByDoctor_IdOrderByCreadoEnDesc(Long doctorId);

    @EntityGraph(attributePaths = {"paciente", "doctor"})
    List<Receta> findTop20ByOrderByCreadoEnDesc();
}
