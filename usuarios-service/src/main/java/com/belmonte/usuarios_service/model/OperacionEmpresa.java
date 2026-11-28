package com.belmonte.usuarios_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "operaciones_empresa")
public class OperacionEmpresa {
    @Id
    @Column(length = 100)
    private String clave;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(name = "operacion", nullable = false, length = 20)
    private String operacion;

    @Column(name = "empresa_id")
    private Long empresaId;

    @Column(name = "solicitud_hash", length = 64)
    private String solicitudHash;

    @Column(name = "estado", nullable = false, length = 20)
    private String estado;

    @Column(name = "respuesta_codigo")
    private Integer respuestaCodigo;

    @Lob
    @Column(name = "respuesta_json")
    private String respuestaJson;

    @Column(name = "creado_en", nullable = false)
    private OffsetDateTime creadoEn;

    @Column(name = "expira_en")
    private OffsetDateTime expiraEn;

    protected OperacionEmpresa() {}

    public String getClave() { return clave; }
    public Long getActorId() { return actorId; }
    public String getOperacion() { return operacion; }
    public Long getEmpresaId() { return empresaId; }
    public String getSolicitudHash() { return solicitudHash; }
    public String getEstado() { return estado; }
    public Integer getRespuestaCodigo() { return respuestaCodigo; }
    public String getRespuestaJson() { return respuestaJson; }
    public OffsetDateTime getCreadoEn() { return creadoEn; }
    public OffsetDateTime getExpiraEn() { return expiraEn; }
}
