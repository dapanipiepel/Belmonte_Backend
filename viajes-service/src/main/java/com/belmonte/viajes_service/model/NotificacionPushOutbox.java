package com.belmonte.viajes_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;

@Entity
@Table(name = "notificaciones_push_outbox")
public class NotificacionPushOutbox {
    @Id
    @Column(name = "event_id", nullable = false, length = 36)
    private String eventId;

    @Column(name = "traslado_id", nullable = false)
    private Long trasladoId;

    @Lob
    @Column(name = "usuario_ids_json", nullable = false)
    private String usuarioIdsJson;

    @Column(name = "estado_traslado", nullable = false, length = 20)
    private String estadoTraslado;

    @Column(nullable = false, length = 160)
    private String titulo;

    @Column(nullable = false, length = 2000)
    private String cuerpo;

    @Column(nullable = false, length = 20)
    private String estado;

    @Column(nullable = false)
    private int intentos;

    @Column(name = "disponible_en", nullable = false)
    private OffsetDateTime disponibleEn;

    @Column(name = "reclamo_hasta")
    private OffsetDateTime reclamoHasta;

    @Column(name = "reclamo_id", length = 36)
    private String reclamoId;

    @Column(name = "creado_en", nullable = false)
    private OffsetDateTime creadoEn;

    @Column(name = "expira_en", nullable = false)
    private OffsetDateTime expiraEn;

    @Column(name = "enviado_en")
    private OffsetDateTime enviadoEn;

    @Column(name = "fallido_en")
    private OffsetDateTime fallidoEn;

    @Column(name = "ultimo_error", length = 100)
    private String ultimoError;

    @Lob
    @Column(name = "tokens_pendientes_json")
    private String tokensPendientesJson;

    public NotificacionPushOutbox() {}

    public void setEventId(String eventId) { this.eventId = eventId; }
    public void setTrasladoId(Long trasladoId) { this.trasladoId = trasladoId; }
    public void setUsuarioIdsJson(String usuarioIdsJson) { this.usuarioIdsJson = usuarioIdsJson; }
    public void setEstadoTraslado(String estadoTraslado) { this.estadoTraslado = estadoTraslado; }
    public void setTitulo(String titulo) { this.titulo = titulo; }
    public void setCuerpo(String cuerpo) { this.cuerpo = cuerpo; }
    public void setEstado(String estado) { this.estado = estado; }
    public void setIntentos(int intentos) { this.intentos = intentos; }
    public void setDisponibleEn(OffsetDateTime disponibleEn) { this.disponibleEn = disponibleEn; }
    public void setCreadoEn(OffsetDateTime creadoEn) { this.creadoEn = creadoEn; }
    public void setExpiraEn(OffsetDateTime expiraEn) { this.expiraEn = expiraEn; }
    public void setFallidoEn(OffsetDateTime fallidoEn) { this.fallidoEn = fallidoEn; }
    public void setTokensPendientesJson(String tokensPendientesJson) { this.tokensPendientesJson = tokensPendientesJson; }

    public String getEventId() { return eventId; }
    public Long getTrasladoId() { return trasladoId; }
    public String getUsuarioIdsJson() { return usuarioIdsJson; }
    public String getEstadoTraslado() { return estadoTraslado; }
    public String getTitulo() { return titulo; }
    public String getCuerpo() { return cuerpo; }
    public String getEstado() { return estado; }
    public int getIntentos() { return intentos; }
    public String getReclamoId() { return reclamoId; }
    public OffsetDateTime getExpiraEn() { return expiraEn; }
    public OffsetDateTime getFallidoEn() { return fallidoEn; }
    public String getUltimoError() { return ultimoError; }
    public String getTokensPendientesJson() { return tokensPendientesJson; }
}
