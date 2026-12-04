package com.sigesmed.api.repository;

import java.util.List;
import java.util.Optional;

import com.sigesmed.api.domain.entity.Medicamento;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicamentoRepository extends JpaRepository<Medicamento, Long> {
    Optional<Medicamento> findByCodigoIgnoreCase(String codigo);
    List<Medicamento> findAllByOrderByNombreAsc();
}
