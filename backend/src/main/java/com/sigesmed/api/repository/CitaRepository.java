package com.sigesmed.api.repository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.sigesmed.api.domain.entity.Cita;
import com.sigesmed.api.domain.enums.EstadoCita;
import jakarta.persistence.LockModeType;

public interface CitaRepository extends JpaRepository<Cita, Long> {
    boolean existsByHorario_IdAndEstadoIn(Long horarioId, Collection<EstadoCita> estados);

    @Query("""
        select case when count(c) > 0 then true else false end
        from Cita c
        where c.paciente.id = :patientId
          and c.horario.fecha = :date and c.horario.hora = :time
          and c.estado in :activeStates
        """)
    boolean existsActiveForPatientAt(@Param("patientId") Long patientId,
            @Param("date") LocalDate date, @Param("time") LocalTime time,
            @Param("activeStates") Collection<EstadoCita> activeStates);

    @Query("""
        select c.horario.hora from Cita c
        where c.paciente.usuario.id = :userId
          and c.horario.fecha = :date and c.estado in :activeStates
        """)
    List<LocalTime> findActiveTimesForUserAndDate(@Param("userId") Long userId,
            @Param("date") LocalDate date, @Param("activeStates") Collection<EstadoCita> activeStates);

    Optional<Cita> findByIdAndPaciente_Id(Long id, Long pacienteId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cita c where c.id = :id and c.paciente.id = :patientId")
    Optional<Cita> findByIdAndPaciente_IdForUpdate(@Param("id") Long id,
            @Param("patientId") Long pacienteId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Cita c where c.id = :id")
    Optional<Cita> findByIdForUpdate(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update Cita c
        set c.estado = :expiredState
        where c.estado in :activeStates
          and c.horario.id in (
            select h.id from Horario h
            where h.fecha < :today or (h.fecha = :today and h.hora < :nowTime)
          )
        """)
    int marcarCitasVencidas(@Param("activeStates") Collection<EstadoCita> activeStates,
            @Param("expiredState") EstadoCita expiredState,
            @Param("today") LocalDate today,
            @Param("nowTime") LocalTime nowTime);

    boolean existsByHorario_Id(Long horarioId);
    boolean existsByEspecialidad_Id(Long especialidadId);

    @Query("""
        select c from Cita c
        join fetch c.horario h
        left join fetch h.doctor d
        left join fetch d.especialidades
        join fetch c.paciente
        left join fetch c.especialidad
        left join fetch c.servicioComplementario
        where c.paciente.id = :patientId and c.estado in :states
        order by h.fecha desc, h.hora desc
        """)
    List<Cita> findPatientCitas(@Param("patientId") Long patientId,
            @Param("states") Collection<EstadoCita> states);

    @Query("""
        select c from Cita c
        join fetch c.horario h
        left join fetch h.doctor
        join fetch c.paciente p
        left join fetch c.especialidad
        left join fetch c.servicioComplementario
        where p.usuario.id = :usuarioId and c.estado in :states and h.fecha >= :hoy
        order by h.fecha asc, h.hora asc
        """)
    List<Cita> findProximasByUsuario(@Param("usuarioId") Long usuarioId,
            @Param("states") Collection<EstadoCita> states, @Param("hoy") LocalDate hoy);

    @Query("""
        select c from Cita c
        join fetch c.horario h
        left join fetch h.doctor d
        left join fetch d.especialidades
        join fetch c.paciente
        left join fetch c.especialidad
        left join fetch c.servicioComplementario
        where (:estado is null or c.estado = :estado)
          and (:fecha is null or h.fecha = :fecha)
        order by h.fecha desc, h.hora desc
        """)
    List<Cita> findAgenda(@Param("estado") EstadoCita estado, @Param("fecha") LocalDate fecha);

    @Query("""
        select c from Cita c
        join fetch c.horario h
        left join fetch h.doctor d
        left join fetch d.especialidades
        join fetch c.paciente
        left join fetch c.especialidad
        left join fetch c.servicioComplementario
        where h.doctor.id = :doctorId
          and (:estado is null or c.estado = :estado)
          and (:fecha is null or h.fecha = :fecha)
        order by h.fecha desc, h.hora desc
        """)
    List<Cita> findByDoctor(@Param("doctorId") Long doctorId,
            @Param("estado") EstadoCita estado, @Param("fecha") LocalDate fecha);

    @Query("""
        select c from Cita c
        join fetch c.horario h
        left join fetch h.doctor
        join fetch c.paciente
        left join fetch c.especialidad
        left join fetch c.servicioComplementario
        where h.fecha >= :desde and h.fecha <= :hasta
        order by h.fecha desc, h.hora desc
        """)
    List<Cita> findForReportBetween(@Param("desde") LocalDate desde, @Param("hasta") LocalDate hasta);
}
