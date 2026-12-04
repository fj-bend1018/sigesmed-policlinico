package com.sigesmed.api.repository;

import java.util.Optional;

import com.sigesmed.api.domain.entity.ConsultaClinica;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsultaClinicaRepository extends JpaRepository<ConsultaClinica, Long> {
    Optional<ConsultaClinica> findByCita_Id(Long citaId);
}
