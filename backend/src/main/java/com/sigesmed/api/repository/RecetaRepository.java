package com.sigesmed.api.repository;

import java.util.List;

import com.sigesmed.api.domain.entity.Receta;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecetaRepository extends JpaRepository<Receta, Long> {
    List<Receta> findByCita_IdOrderByCreadoEnDesc(Long citaId);
    List<Receta> findByPaciente_IdOrderByCreadoEnDesc(Long pacienteId);
    List<Receta> findByDoctor_IdOrderByCreadoEnDesc(Long doctorId);
    List<Receta> findTop20ByOrderByCreadoEnDesc();
}
