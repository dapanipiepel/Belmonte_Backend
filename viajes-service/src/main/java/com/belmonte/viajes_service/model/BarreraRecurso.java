package com.belmonte.viajes_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Entity
@Table(name = "barreras_recurso")
public class BarreraRecurso {
    @Id
    @Column(name = "operacion_id", nullable = false, length = 36)
    private String operacionId;

    @Column(name = "tipo_recurso", nullable = false, length = 20)
    private String tipoRecurso;

    @Column(name = "recurso_id", nullable = false)
    private Long recursoId;

    @Column(name = "estado", nullable = false, length = 20)
    private String estado;

    @Column(name = "proposito", nullable = false, length = 20)
    private String proposito;

    @Column(name = "creado_en", nullable = false)
    private OffsetDateTime creadoEn;

    @Column(name = "expira_en")
    private OffsetDateTime expiraEn;

    protected BarreraRecurso() {}

    public BarreraRecurso(String operacionId, String tipoRecurso, Long recursoId, String proposito) {
        this(operacionId, tipoRecurso, recursoId, proposito,
                OffsetDateTime.now(ZoneOffset.UTC),
                OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(5));
    }

    public BarreraRecurso(String operacionId, String tipoRecurso, Long recursoId, String proposito,
                          OffsetDateTime creadoEn, OffsetDateTime expiraEn) {
        this.operacionId = operacionId;
        this.tipoRecurso = tipoRecurso;
        this.recursoId = recursoId;
        this.estado = "ABIERTA";
        this.proposito = proposito;
        this.creadoEn = creadoEn;
        this.expiraEn = expiraEn;
    }

    public String getOperacionId() { return operacionId; }
    public String getTipoRecurso() { return tipoRecurso; }
    public Long getRecursoId() { return recursoId; }
    public String getEstado() { return estado; }
    public String getProposito() { return proposito; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
    public OffsetDateTime getExpiraEn() { return expiraEn; }

    public boolean estaExpirada(OffsetDateTime ahora) {
        return "ABIERTA".equals(estado) && expiraEn != null && !expiraEn.isAfter(ahora);
    }

    public void cerrar() { estado = "CERRADA"; }
    public void rechazar() { estado = "RECHAZADA"; }
}
