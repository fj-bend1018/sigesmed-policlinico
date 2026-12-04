package com.sigesmed.api.dto.cita;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Set;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.entity.Paciente;
import com.sigesmed.api.domain.entity.Pago;
import com.sigesmed.api.domain.entity.ServicioComplementario;
import com.sigesmed.api.domain.entity.Usuario;
import com.sigesmed.api.domain.enums.EstadoCita;
import com.sigesmed.api.domain.enums.EstadoPago;
import com.sigesmed.api.domain.enums.RolUsuario;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class ComprobantePagoResponseTest {

    @Test
    void from_cubreServicioEspecialidadDoctorNuloYPagoConOSinId() {
        Usuario u = new Usuario("70000001", "h", RolUsuario.PACIENTE);
        Paciente p = new Paciente(u, "Ana", "Torres", "Vega", "70000001", LocalDate.of(1995, 1, 1), "ana@test.pe");
        Especialidad esp1 = new Especialidad("Pediatría");
        Doctor doc = new Doctor("Dra. Carmen", "CMP-1", Set.of(esp1));
        Horario hDoc = new Horario(doc, LocalDate.of(2026, 12, 10), LocalTime.of(9, 0));

        // 1. Con especialidad explícita y pago con ID
        Cita cEsp = new Cita(p, hDoc, esp1, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cEsp, "id", 10L);
        Pago pagoConId = new Pago("EFECTIVO", new BigDecimal("40.00"), EstadoPago.PAGADO, u);
        ReflectionTestUtils.setField(pagoConId, "id", 42L);
        ComprobantePagoResponse rEsp = ComprobantePagoResponse.from(cEsp, pagoConId, "48291637");
        assertEquals("CMP-PAGO-000042", rEsp.codigoComprobante());
        assertEquals("Pediatría", rEsp.atencion());
        assertEquals("Dra. Carmen", rEsp.doctor());

        // 2. Con servicio complementario (sin doctor en horario) y pago sin ID
        ServicioComplementario srv = new ServicioComplementario("Ecografías");
        Horario hSrv = new Horario(srv, LocalDate.of(2026, 12, 11), LocalTime.of(10, 0));
        Cita cSrv = new Cita(p, hSrv, srv, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cSrv, "id", 11L);
        Pago pagoSinId = new Pago("YAPE", new BigDecimal("35.00"), EstadoPago.PAGADO, u);
        ComprobantePagoResponse rSrv = ComprobantePagoResponse.from(cSrv, pagoSinId, "48291637");
        assertEquals("CMP-PAGO-000000", rSrv.codigoComprobante());
        assertEquals("Ecografías", rSrv.atencion());
        assertNull(rSrv.doctor());

        // 3. Sin servicio ni especialidad explícita: fallback a especialidad del doctor y doctor nulo
        Cita cDocFallback = new Cita(p, hDoc, (Especialidad) null, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cDocFallback, "id", 12L);
        assertEquals("Pediatría", ComprobantePagoResponse.from(cDocFallback, pagoConId, "admin").atencion());

        Cita cSinNada = new Cita(p, hSrv, (Especialidad) null, EstadoCita.CONFIRMADA, OffsetDateTime.now());
        ReflectionTestUtils.setField(cSinNada, "id", 13L);
        ComprobantePagoResponse rSinNada = ComprobantePagoResponse.from(cSinNada, pagoConId, "admin");
        assertEquals("", rSinNada.atencion());
        assertNull(rSinNada.doctor());
    }
}
