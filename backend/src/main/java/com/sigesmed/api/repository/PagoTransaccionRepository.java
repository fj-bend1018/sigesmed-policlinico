package com.sigesmed.api.repository;

import java.util.List;
import java.util.Optional;

import com.sigesmed.api.domain.entity.PagoTransaccion;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PagoTransaccionRepository extends JpaRepository<PagoTransaccion, Long> {
    Optional<PagoTransaccion> findByExternalId(String externalId);
    List<PagoTransaccion> findByCita_IdOrderByCreadoEnDesc(Long citaId);
    List<PagoTransaccion> findAllByOrderByCreadoEnDesc();
}
