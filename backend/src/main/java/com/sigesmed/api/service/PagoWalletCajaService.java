package com.sigesmed.api.service;

import java.util.Locale;
import java.util.Set;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.EstadoPago;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.PagoRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import com.sigesmed.api.repository.UsuarioRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PagoWalletCajaService {
    private final CitaRepository citaRepository;
    private final PagoRepository pagoRepository;
    private final PagoTransaccionRepository transaccionRepository;
    private final UsuarioRepository usuarioRepository;

    public PagoWalletCajaService(CitaRepository citaRepository, PagoRepository pagoRepository,
            PagoTransaccionRepository transaccionRepository, UsuarioRepository usuarioRepository) {
        this.citaRepository = citaRepository;
        this.pagoRepository = pagoRepository;
        this.transaccionRepository = transaccionRepository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional
    public PagoTransaccion confirmarEnCaja(Long transaccionId, Long usuarioId) {
        PagoTransaccion reference = transaccionRepository.findById(transaccionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transacción no encontrada."));
        Cita cita = citaRepository.findByIdForUpdate(reference.getCita().getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cita no encontrada."));
        PagoTransaccion tx = transaccionRepository.findByIdForUpdate(transaccionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Transacción no encontrada."));
        Usuario usuario = usuarioRepository.findById(usuarioId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado."));
        if (usuario.getRol() != RolUsuario.RECEPCIONISTA) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo recepción puede verificar este pago.");
        }
        if (!Set.of("YAPE", "PLIN").contains(tx.getProveedor().toUpperCase(Locale.ROOT))
                || !"PENDIENTE_VERIFICACION".equals(tx.getEstado())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Esta transacción no está pendiente de verificación en caja.");
        }
        if (cita.getPago() != null || cita.getEstado() != EstadoCita.RESERVADA) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cita ya fue pagada o dejó de estar reservada.");
        }
        Pago pago = pagoRepository.save(new Pago(tx.getProveedor(), tx.getMonto(), EstadoPago.PAGADO, usuario));
        cita.confirmarConPago(pago);
        citaRepository.save(cita);
        tx.setEstado("APROBADO");
        tx.setDetalle("Pago verificado por recepción.");
        return transaccionRepository.save(tx);
    }
}
