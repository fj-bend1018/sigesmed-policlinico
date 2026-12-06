package com.sigesmed.api.domain.entity;

import java.math.BigDecimal;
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
@Table(name = "pago_transaccion")
public class PagoTransaccion {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "cita_id", nullable = false)
    private Cita cita;
    @Column(nullable = false, length = 40) private String proveedor;
    @Column(name = "external_id", unique = true, length = 120) private String externalId;
    @Column(name = "idempotency_key", unique = true, length = 100) private String idempotencyKey;
    @Column(nullable = false, length = 40) private String estado;
    @Column(nullable = false, precision = 10, scale = 2) private BigDecimal monto;
    @Column(length = 300) private String detalle;
    @Column(name = "creado_en", nullable = false) private OffsetDateTime creadoEn = OffsetDateTime.now();
    @Column(name = "actualizado_en", nullable = false) private OffsetDateTime actualizadoEn = OffsetDateTime.now();

    protected PagoTransaccion() { }

    public PagoTransaccion(Cita cita, String proveedor, String externalId,
            String estado, BigDecimal monto, String detalle) {
        this(cita, proveedor, externalId, estado, monto, detalle, null);
    }

    public PagoTransaccion(Cita cita, String proveedor, String externalId,
            String estado, BigDecimal monto, String detalle, String idempotencyKey) {
        this.cita = cita;
        this.proveedor = proveedor;
        this.externalId = externalId;
        this.estado = estado;
        this.monto = monto;
        this.detalle = detalle;
        this.idempotencyKey = idempotencyKey;
    }

    public Long getId() { return id; }
    public Cita getCita() { return cita; }
    public String getProveedor() { return proveedor; }
    public String getExternalId() { return externalId; }
    public void setExternalId(String externalId) { this.externalId = externalId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public String getEstado() { return estado; }
    public void setEstado(String estado) { this.estado = estado; this.actualizadoEn = OffsetDateTime.now(); }
    public BigDecimal getMonto() { return monto; }
    public String getDetalle() { return detalle; }
    public void setDetalle(String detalle) { this.detalle = detalle; this.actualizadoEn = OffsetDateTime.now(); }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
    public OffsetDateTime getActualizadoEn() { return actualizadoEn; }
}
