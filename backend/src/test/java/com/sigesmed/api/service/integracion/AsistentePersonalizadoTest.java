package com.sigesmed.api.service.integracion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.entity.Doctor;
import com.sigesmed.api.domain.entity.Especialidad;
import com.sigesmed.api.domain.entity.Horario;
import com.sigesmed.api.domain.enums.EstadoCita;

class AsistentePersonalizadoTest {

    private Cita cita(EstadoCita estado, int dia) {
        Cita cita = mock(Cita.class);
        Horario horario = mock(Horario.class);
        Doctor doctor = mock(Doctor.class);
        Especialidad especialidad = mock(Especialidad.class);
        when(doctor.getNombre()).thenReturn("Dra. Salazar");
        when(especialidad.getNombre()).thenReturn("Pediatría general");
        when(horario.getDoctor()).thenReturn(doctor);
        when(horario.getFecha()).thenReturn(LocalDate.of(2026, 12, dia));
        when(horario.getHora()).thenReturn(LocalTime.of(11, 0));
        when(cita.getHorario()).thenReturn(horario);
        when(cita.getEspecialidad()).thenReturn(especialidad);
        when(cita.getEstado()).thenReturn(estado);
        return cita;
    }

    @Test
    void detectaPreguntasSobreCitasPropias() {
        assertTrue(AsistentePersonalizado.preguntaPorCitas("¿Cuándo es mi próxima cita?"));
        assertTrue(AsistentePersonalizado.preguntaPorCitas("mis pagos"));
        assertTrue(AsistentePersonalizado.preguntaPorCitas("¿Tengo citas?"));
        assertFalse(AsistentePersonalizado.preguntaPorCitas("¿Cuál es el horario?"));
        assertFalse(AsistentePersonalizado.preguntaPorCitas(null));
    }

    @Test
    void respondeSinCitasYConCitasPendientesDePago() {
        assertTrue(AsistentePersonalizado.responder(List.of()).contains("No tienes citas próximas"));
        assertTrue(AsistentePersonalizado.responder(null).contains("Reservar cita"));

        String texto = AsistentePersonalizado.responder(List.of(
                cita(EstadoCita.CONFIRMADA, 9), cita(EstadoCita.RESERVADA, 10)));
        assertTrue(texto.contains("09/12/2026 11:00"));
        assertTrue(texto.contains("Pediatría general con Dra. Salazar (confirmada)"));
        assertTrue(texto.contains("1 cita reservada pendiente de pago"));

        String muchas = AsistentePersonalizado.responder(List.of(
                cita(EstadoCita.CONFIRMADA, 9), cita(EstadoCita.CONFIRMADA, 10),
                cita(EstadoCita.CONFIRMADA, 11), cita(EstadoCita.CONFIRMADA, 12)));
        assertTrue(muchas.contains("Ves el resto en «Mis citas»"));
        assertFalse(muchas.contains("pendiente de pago"));
    }
}
