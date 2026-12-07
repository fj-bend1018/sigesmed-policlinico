package com.sigesmed.api.service.integracion;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.enums.EstadoCita;

/** Respuestas del asistente que usan las citas del paciente autenticado. No llama a servicios externos. */
public final class AsistentePersonalizado {
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_CITAS = 3;

    private AsistentePersonalizado() { }

    /** Detecta preguntas sobre las citas o pagos del propio usuario ("mi próxima cita", "mis pagos"...). */
    public static boolean preguntaPorCitas(String pregunta) {
        if (pregunta == null) return false;
        String q = pregunta.toLowerCase(Locale.ROOT);
        boolean propio = q.contains("mi ") || q.contains("mis ") || q.contains("tengo");
        boolean tema = q.contains("cita") || q.contains("turno") || q.contains("pago") || q.contains("reserva");
        return (propio && tema) || q.contains("próxima cita") || q.contains("proxima cita");
    }

    public static String responder(List<Cita> citas) {
        if (citas == null || citas.isEmpty()) {
            return "No tienes citas próximas. Puedes reservar una desde «Reservar cita».";
        }
        StringBuilder text = new StringBuilder("Tus próximas citas: ");
        int shown = Math.min(citas.size(), MAX_CITAS);
        for (int i = 0; i < shown; i++) {
            Cita cita = citas.get(i);
            if (i > 0) text.append(" · ");
            text.append(cita.getHorario().getFecha().format(FECHA)).append(' ')
                    .append(cita.getHorario().getHora().format(HORA)).append(" – ")
                    .append(servicio(cita));
            if (cita.getHorario().getDoctor() != null) {
                text.append(" con ").append(cita.getHorario().getDoctor().getNombre());
            }
            text.append(" (").append(cita.getEstado() == EstadoCita.CONFIRMADA ? "confirmada" : "reservada").append(')');
        }
        text.append('.');
        long pendientes = citas.stream().filter(c -> c.getEstado() == EstadoCita.RESERVADA).count();
        if (pendientes > 0) {
            text.append(" Tienes ").append(pendientes)
                    .append(pendientes == 1 ? " cita reservada" : " citas reservadas")
                    .append(" pendiente de pago: complétalo desde «Mis citas» para confirmarla.");
        }
        if (citas.size() > shown) {
            text.append(" Ves el resto en «Mis citas».");
        }
        return text.toString();
    }

    private static String servicio(Cita cita) {
        if (cita.getServicioComplementario() != null) return cita.getServicioComplementario().getNombre();
        if (cita.getEspecialidad() != null) return cita.getEspecialidad().getNombre();
        return "Atención médica";
    }
}
