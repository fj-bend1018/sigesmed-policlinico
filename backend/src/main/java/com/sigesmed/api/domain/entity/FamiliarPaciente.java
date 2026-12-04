package com.sigesmed.api.domain.entity;

import java.time.LocalDate;
import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "familiar_paciente")
public class FamiliarPaciente {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "paciente_titular_id", nullable = false)
    private Paciente pacienteTitular;
    @Column(nullable = false, length = 8) private String dni;
    @Column(nullable = false, length = 120) private String nombres;
    @Column(nullable = false, length = 120) private String apellidos;
    @Column(nullable = false, length = 60) private String parentesco;
    @Column(name = "fecha_nacimiento") private LocalDate fechaNacimiento;
    @Column(name = "creado_en", nullable = false) private OffsetDateTime creadoEn = OffsetDateTime.now();

    protected FamiliarPaciente() { }

    public FamiliarPaciente(Paciente pacienteTitular, String dni, String nombres, String apellidos,
            String parentesco, LocalDate fechaNacimiento) {
        this.pacienteTitular = pacienteTitular;
        this.dni = dni;
        this.nombres = nombres;
        this.apellidos = apellidos;
        this.parentesco = parentesco;
        this.fechaNacimiento = fechaNacimiento;
    }

    public Long getId() { return id; }
    public Paciente getPacienteTitular() { return pacienteTitular; }
    public String getDni() { return dni; }
    public String getNombres() { return nombres; }
    public String getApellidos() { return apellidos; }
    public String getParentesco() { return parentesco; }
    public LocalDate getFechaNacimiento() { return fechaNacimiento; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
}
