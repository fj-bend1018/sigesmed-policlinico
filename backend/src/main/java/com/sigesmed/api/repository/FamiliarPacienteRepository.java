package com.sigesmed.api.repository;

import java.util.List;

import com.sigesmed.api.domain.entity.FamiliarPaciente;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FamiliarPacienteRepository extends JpaRepository<FamiliarPaciente, Long> {
    List<FamiliarPaciente> findByPacienteTitular_IdOrderByIdDesc(Long pacienteId);
    boolean existsByPacienteTitular_IdAndDni(Long pacienteId, String dni);
}
