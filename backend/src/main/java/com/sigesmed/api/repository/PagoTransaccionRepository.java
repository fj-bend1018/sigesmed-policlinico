package com.sigesmed.api.repository;

import java.util.List;
import java.util.Optional;

import com.sigesmed.api.domain.entity.PagoTransaccion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface PagoTransaccionRepository extends JpaRepository<PagoTransaccion, Long> {
    Optional<PagoTransaccion> findByExternalId(String externalId);
    Optional<PagoTransaccion> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select tx from PagoTransaccion tx where tx.id = :id")
    Optional<PagoTransaccion> findByIdForUpdate(@Param("id") Long id);
    List<PagoTransaccion> findByCita_IdOrderByCreadoEnDesc(Long citaId);

    @Query("""
        select tx from PagoTransaccion tx
        join fetch tx.cita c
        join fetch c.paciente
        order by tx.creadoEn desc
        """)
    List<PagoTransaccion> findAllByOrderByCreadoEnDesc();
}
