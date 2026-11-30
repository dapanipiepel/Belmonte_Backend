package com.belmonte.usuarios_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;

@Entity
@Table(name = "dispositivos_fcm", uniqueConstraints = {
        @UniqueConstraint(name = "uq_dispositivos_fcm_token", columnNames = "token")
})
public class DispositivoFcm {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_dispositivo")
    private Long idDispositivo;

    @Column(name = "usuario_id", nullable = false)
    private Long usuarioId;

    @Column(name = "token", nullable = false, length = 512)
    private String token;

    @Column(name = "plataforma", nullable = false, length = 20)
    private String plataforma;

    @Column(name = "activo", nullable = false)
    private Integer activo = 1;

    @Column(name = "fecha_actualizacion", nullable = false)
    private LocalDateTime fechaActualizacion;

    protected DispositivoFcm() {}

    public DispositivoFcm(Long usuarioId, String token, String plataforma, LocalDateTime fechaActualizacion) {
        this.usuarioId = usuarioId;
        this.token = token;
        this.plataforma = plataforma;
        this.activo = 1;
        this.fechaActualizacion = fechaActualizacion;
    }

    public void actualizar(Long usuarioId, String plataforma, LocalDateTime fechaActualizacion) {
        this.usuarioId = usuarioId;
        this.plataforma = plataforma;
        this.activo = 1;
        this.fechaActualizacion = fechaActualizacion;
    }

    public void desactivar(LocalDateTime fechaActualizacion) {
        this.activo = 0;
        this.fechaActualizacion = fechaActualizacion;
    }

    public Long getIdDispositivo() {
        return idDispositivo;
    }

    public Long getUsuarioId() {
        return usuarioId;
    }

    public String getToken() {
        return token;
    }

    public String getPlataforma() {
        return plataforma;
    }

    public Integer getActivo() {
        return activo;
    }

    public LocalDateTime getFechaActualizacion() {
        return fechaActualizacion;
    }
}
