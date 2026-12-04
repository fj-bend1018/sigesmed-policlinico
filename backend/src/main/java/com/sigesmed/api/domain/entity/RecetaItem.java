package com.sigesmed.api.domain.entity;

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
@Table(name = "receta_item")
public class RecetaItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "receta_id", nullable = false)
    private Receta receta;
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "medicamento_id")
    private Medicamento medicamento;
    @Column(name = "nombre_medicamento", nullable = false, length = 180) private String nombreMedicamento;
    @Column(length = 40) private String rxcui;
    @Column(nullable = false, length = 80) private String dosis;
    @Column(nullable = false, length = 80) private String frecuencia;
    @Column(nullable = false, length = 80) private String duracion;
    @Column(length = 300) private String indicaciones;

    protected RecetaItem() { }

    public RecetaItem(Medicamento medicamento, String nombreMedicamento, String rxcui,
            String dosis, String frecuencia, String duracion, String indicaciones) {
        this.medicamento = medicamento;
        this.nombreMedicamento = nombreMedicamento;
        this.rxcui = rxcui;
        this.dosis = dosis;
        this.frecuencia = frecuencia;
        this.duracion = duracion;
        this.indicaciones = indicaciones;
    }

    public Long getId() { return id; }
    public Receta getReceta() { return receta; }
    void setReceta(Receta receta) { this.receta = receta; }
    public Medicamento getMedicamento() { return medicamento; }
    public String getNombreMedicamento() { return nombreMedicamento; }
    public String getRxcui() { return rxcui; }
    public String getDosis() { return dosis; }
    public String getFrecuencia() { return frecuencia; }
    public String getDuracion() { return duracion; }
    public String getIndicaciones() { return indicaciones; }
}
