package com.sigesmed.api.controller;

import java.util.List;
import java.util.Map;

import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/recepcionista")
public class RecepcionPagosController {
    private final PagoTransaccionRepository txRepo;

    public RecepcionPagosController(PagoTransaccionRepository txRepo) {
        this.txRepo = txRepo;
    }

    @GetMapping("/transacciones")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> listarTransacciones() {
        return txRepo.findAllByOrderByCreadoEnDesc().stream().map(RecepcionPagosController::toMap).toList();
    }

    @GetMapping("/transacciones/{id}")
    @Transactional(readOnly = true)
    public Map<String, Object> detalleTransaccion(@PathVariable Long id) {
        PagoTransaccion tx = txRepo.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return toMap(tx);
    }

    static Map<String, Object> toMap(PagoTransaccion tx) {
        return Map.of(
                "id", tx.getId(),
                "citaId", tx.getCita().getId(),
                "paciente", tx.getCita().getPaciente().getNombre() + " " + tx.getCita().getPaciente().getApellidoPaterno(),
                "dni", tx.getCita().getPaciente().getDni(),
                "proveedor", tx.getProveedor(),
                "externalId", tx.getExternalId() == null ? "" : tx.getExternalId(),
                "estado", tx.getEstado(),
                "monto", tx.getMonto(),
                "detalle", tx.getDetalle() == null ? "" : tx.getDetalle(),
                "fecha", tx.getCreadoEn().toString()
        );
    }
}
