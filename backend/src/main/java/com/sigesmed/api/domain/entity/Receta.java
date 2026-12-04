package com.sigesmed.api.domain.entity;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "receta")
public class Receta {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cita_id", nullable = false)
    private Cita cita;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "paciente_id", nullable = false)
    private Paciente paciente;
    @Column(length = 300) private String diagnostico;
    @Column(name = "indicaciones_generales", columnDefinition = "TEXT") private String indicacionesGenerales;
    @Column(nullable = false, length = 30) private String estado = "EMITIDA";
    @Column(name = "creado_en", nullable = false) private OffsetDateTime creadoEn = OffsetDateTime.now();
    @OneToMany(mappedBy = "receta", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<RecetaItem> items = new ArrayList<>();

    protected Receta() { }

    public Receta(Cita cita, Doctor doctor, Paciente paciente, String diagnostico,
            String indicacionesGenerales, String estado) {
        this.cita = cita;
        this.doctor = doctor;
        this.paciente = paciente;
        this.diagnostico = diagnostico;
        this.indicacionesGenerales = indicacionesGenerales;
        this.estado = estado == null ? "EMITIDA" : estado;
    }

    public void addItem(RecetaItem item) {
        item.setReceta(this);
        this.items.add(item);
    }

    public Long getId() { return id; }
    public Cita getCita() { return cita; }
    public Doctor getDoctor() { return doctor; }
    public Paciente getPaciente() { return paciente; }
    public String getDiagnostico() { return diagnostico; }
    public void setDiagnostico(String diagnostico) { this.diagnostico = diagnostico; }
    public String getIndicacionesGenerales() { return indicacionesGenerales; }
    public void setIndicacionesGenerales(String indicacionesGenerales) { this.indicacionesGenerales = indicacionesGenerales; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
    public List<RecetaItem> getItems() { return items; }
}
