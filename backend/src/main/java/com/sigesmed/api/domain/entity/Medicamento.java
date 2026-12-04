package com.sigesmed.api.domain.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "medicamento")
public class Medicamento {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 40) private String codigo;
    @Column(length = 40) private String rxcui;
    @Column(nullable = false, length = 180) private String nombre;
    @Column(nullable = false, length = 120) private String presentacion;
    @Column(nullable = false) private Integer stock = 0;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal precio = BigDecimal.ZERO;
    @Column(nullable = false, length = 30) private String estado = "DISPONIBLE";
    @Column(name = "imagen_url", length = 500) private String imagenUrl;
    @Column(name = "creado_en", nullable = false) private OffsetDateTime creadoEn = OffsetDateTime.now();

    protected Medicamento() { }

    public Medicamento(String codigo, String rxcui, String nombre, String presentacion,
            Integer stock, BigDecimal precio, String imagenUrl) {
        this.codigo = codigo;
        this.rxcui = rxcui;
        this.nombre = nombre;
        this.presentacion = presentacion;
        this.stock = stock == null ? 0 : Math.max(0, stock);
        this.precio = precio == null ? BigDecimal.ZERO : precio;
        this.imagenUrl = imagenUrl;
        recalcularEstado();
    }

    public void recalcularEstado() {
        if (this.stock <= 0) {
            this.estado = "AGOTADO";
        } else if (this.stock <= 15) {
            this.estado = "STOCK_BAJO";
        } else {
            this.estado = "DISPONIBLE";
        }
    }

    public Long getId() { return id; }
    public String getCodigo() { return codigo; }
    public void setCodigo(String codigo) { this.codigo = codigo; }
    public String getRxcui() { return rxcui; }
    public void setRxcui(String rxcui) { this.rxcui = rxcui; }
    public String getNombre() { return nombre; }
    public void setNombre(String nombre) { this.nombre = nombre; }
    public String getPresentacion() { return presentacion; }
    public void setPresentacion(String presentacion) { this.presentacion = presentacion; }
    public Integer getStock() { return stock; }
    public void setStock(Integer stock) { this.stock = stock == null ? 0 : Math.max(0, stock); recalcularEstado(); }
    public BigDecimal getPrecio() { return precio; }
    public void setPrecio(BigDecimal precio) { this.precio = precio == null ? BigDecimal.ZERO : precio; }
    public String getEstado() { return estado; }
    public String getImagenUrl() { return imagenUrl; }
    public void setImagenUrl(String imagenUrl) { this.imagenUrl = imagenUrl; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
}
