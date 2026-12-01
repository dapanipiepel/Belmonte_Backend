package com.belmonte.viajes_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Entity
@Table(name = "pagos")
public class Pago {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pago")
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "traslado_id", nullable = false)
    private Traslado traslado;

    @ManyToOne(optional = false)
    @JoinColumn(name = "metodo_pago_id", nullable = false)
    private MetodoPago metodoPago;

    @ManyToOne(optional = false)
    @JoinColumn(name = "estado_pago_id", nullable = false)
    private EstadoPago estadoPago;

    @Column(name = "monto", nullable = false, precision = 12, scale = 2)
    private BigDecimal monto;

    @Column(name = "numero_boleta", unique = true, length = 50)
    private String numeroBoleta;

    @Column(name = "fecha_pago", nullable = false)
    private OffsetDateTime fechaPago;

    protected Pago() {}

    public Pago(Traslado traslado, MetodoPago metodoPago, EstadoPago estadoPago,
                BigDecimal monto, String numeroBoleta, OffsetDateTime fechaPago) {
        this.traslado = traslado;
        this.metodoPago = metodoPago;
        this.estadoPago = estadoPago;
        this.monto = monto;
        this.numeroBoleta = numeroBoleta;
        this.fechaPago = fechaPago;
    }

    public Long getId() { return id; }
    public Traslado getTraslado() { return traslado; }
    public MetodoPago getMetodoPago() { return metodoPago; }
    public EstadoPago getEstadoPago() { return estadoPago; }
    public BigDecimal getMonto() { return monto; }
    public String getNumeroBoleta() { return numeroBoleta; }
    public OffsetDateTime getFechaPago() { return fechaPago; }

    public void asignarNumeroBoleta(String numeroBoleta) {
        this.numeroBoleta = numeroBoleta;
    }
}
