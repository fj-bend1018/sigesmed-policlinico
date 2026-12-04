package com.sigesmed.api.controller;

import java.util.List;
import java.util.Map;

import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/administrador")
public class AdminPagosController {
    private final PagoTransaccionRepository txRepo;

    public AdminPagosController(PagoTransaccionRepository txRepo) {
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
        return RecepcionPagosController.toMap(tx);
    }
}
