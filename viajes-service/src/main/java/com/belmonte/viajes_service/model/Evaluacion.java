package com.belmonte.viajes_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "evaluaciones")
public class Evaluacion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_evaluacion")
    private Long id;

    @OneToOne(optional = false)
    @JoinColumn(name = "traslado_id", nullable = false, unique = true)
    private Traslado traslado;

    @Column(name = "calificacion", nullable = false)
    private Integer calificacion;

    @Column(name = "comentario", length = 255)
    private String comentario;

    @Column(name = "fecha_creacion", nullable = false)
    private OffsetDateTime fechaCreacion;

    protected Evaluacion() {}

    public Evaluacion(Traslado traslado, Integer calificacion, String comentario, OffsetDateTime fechaCreacion) {
        this.traslado = traslado;
        this.calificacion = calificacion;
        this.comentario = comentario;
        this.fechaCreacion = fechaCreacion;
    }

    public Long getId() { return id; }
    public Traslado getTraslado() { return traslado; }
    public Integer getCalificacion() { return calificacion; }
    public String getComentario() { return comentario; }
    public OffsetDateTime getFechaCreacion() { return fechaCreacion; }
}
