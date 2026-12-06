package com.sigesmed.api.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.Set;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.PagoTransaccion;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.RolUsuario;
import com.sigesmed.api.repository.CitaRepository;
import com.sigesmed.api.repository.PagoRepository;
import com.sigesmed.api.repository.PagoTransaccionRepository;
import com.sigesmed.api.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

class PagoWalletCajaServiceTest {
    private CitaRepository citaRepository;
    private PagoRepository pagoRepository;
    private PagoTransaccionRepository transaccionRepository;
    private UsuarioRepository usuarioRepository;
    private PagoWalletCajaService service;

    @BeforeEach
    void setUp() {
        citaRepository = mock(CitaRepository.class);
        pagoRepository = mock(PagoRepository.class);
        transaccionRepository = mock(PagoTransaccionRepository.class);
        usuarioRepository = mock(UsuarioRepository.class);
        service = new PagoWalletCajaService(citaRepository, pagoRepository, transaccionRepository, usuarioRepository);
    }

    private Cita cita() {
        Usuario patientUser = new Usuario("70000001", "hash", RolUsuario.PACIENTE);
        ReflectionTestUtils.setField(patientUser, "id", 50L);
        Paciente patient = new Paciente(patientUser, "Ana", "Torres", "Vega", "70000001",
                LocalDate.of(1995, 1, 1), "ana@example.test");
        Especialidad specialty = new Especialidad("Pediatría");
        Doctor doctor = new Doctor("Dra. Carmen", "CMP-001", Set.of(specialty));
        Horario schedule = new Horario(doctor, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));
        Cita cita = new Cita(patient, schedule, specialty, EstadoCita.RESERVADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cita, "id", 10L);
        return cita;
    }

    private PagoTransaccion transaccion(Cita cita, String proveedor, String estado) {
        PagoTransaccion tx = new PagoTransaccion(cita, proveedor, null, estado,
                new BigDecimal("40.00"), "Pendiente de verificación.");
        ReflectionTestUtils.setField(tx, "id", 20L);
        return tx;
    }

    private Usuario recepcionista(RolUsuario role) {
        Usuario user = new Usuario("48291637", "hash", role);
        ReflectionTestUtils.setField(user, "id", 70L);
        return user;
    }

    private void arrange(PagoTransaccion tx, Usuario user) {
        when(transaccionRepository.findById(20L)).thenReturn(Optional.of(tx));
        when(citaRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(tx.getCita()));
        when(transaccionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(tx));
        when(usuarioRepository.findById(70L)).thenReturn(Optional.of(user));
    }

    @Test
    void confirmaWalletPendienteEnCaja_yAsociaPagoACita() {
        Cita cita = cita();
        PagoTransaccion tx = transaccion(cita, "YAPE", "PENDIENTE_VERIFICACION");
        arrange(tx, recepcionista(RolUsuario.RECEPCIONISTA));
        when(pagoRepository.save(any(Pago.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(citaRepository.save(any(Cita.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(transaccionRepository.save(any(PagoTransaccion.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PagoTransaccion result = service.confirmarEnCaja(20L, 70L);

        assertEquals("APROBADO", result.getEstado());
        assertEquals("Pago verificado por recepción.", result.getDetalle());
        assertEquals(EstadoCita.CONFIRMADA, cita.getEstado());
        assertNotNull(cita.getPago());
        assertEquals("YAPE", cita.getPago().getMetodo());
        assertEquals(new BigDecimal("40.00"), cita.getPago().getMonto());
        verify(pagoRepository).save(any(Pago.class));
        verify(citaRepository).save(cita);
        verify(transaccionRepository).save(tx);
    }

    @Test
    void soloRecepcionPuedeConfirmarYDebeSerWalletPendiente() {
        Cita cita = cita();
        PagoTransaccion card = transaccion(cita, "MERCADOPAGO_TARJETA", "PENDIENTE");
        arrange(card, recepcionista(RolUsuario.RECEPCIONISTA));
        ResponseStatusException wrongProvider = assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L));
        assertEquals(HttpStatus.CONFLICT, wrongProvider.getStatusCode());

        PagoTransaccion approvedWallet = transaccion(cita, "PLIN", "APROBADO");
        arrange(approvedWallet, recepcionista(RolUsuario.RECEPCIONISTA));
        ResponseStatusException wrongState = assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L));
        assertEquals(HttpStatus.CONFLICT, wrongState.getStatusCode());

        PagoTransaccion pendingWallet = transaccion(cita, "PLIN", "PENDIENTE_VERIFICACION");
        arrange(pendingWallet, recepcionista(RolUsuario.PACIENTE));
        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());
    }

    @Test
    void noConfirmaSiLaCitaYaTienePagoODejoDeEstarReservada() {
        Cita paid = cita();
        paid.confirmarConPago(new Pago("EFECTIVO", new BigDecimal("40.00"),
                com.sigesmed.api.domain.enums.EstadoPago.PAGADO, recepcionista(RolUsuario.RECEPCIONISTA)));
        PagoTransaccion paidTx = transaccion(paid, "YAPE", "PENDIENTE_VERIFICACION");
        arrange(paidTx, recepcionista(RolUsuario.RECEPCIONISTA));
        ResponseStatusException alreadyPaid = assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L));
        assertEquals(HttpStatus.CONFLICT, alreadyPaid.getStatusCode());

        Cita cancelled = cita();
        cancelled.setEstado(EstadoCita.CANCELADA);
        PagoTransaccion cancelledTx = transaccion(cancelled, "PLIN", "PENDIENTE_VERIFICACION");
        arrange(cancelledTx, recepcionista(RolUsuario.RECEPCIONISTA));
        ResponseStatusException noLongerReserved = assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L));
        assertEquals(HttpStatus.CONFLICT, noLongerReserved.getStatusCode());
    }

    @Test
    void respondeNotFoundSiFaltaAlgunaReferencia() {
        when(transaccionRepository.findById(20L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L)).getStatusCode());

        Cita cita = cita();
        PagoTransaccion tx = transaccion(cita, "YAPE", "PENDIENTE_VERIFICACION");
        when(transaccionRepository.findById(20L)).thenReturn(Optional.of(tx));
        when(citaRepository.findByIdForUpdate(10L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L)).getStatusCode());

        when(citaRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(cita));
        when(transaccionRepository.findByIdForUpdate(20L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L)).getStatusCode());

        when(transaccionRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(tx));
        when(usuarioRepository.findById(70L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.confirmarEnCaja(20L, 70L)).getStatusCode());
    }
}
