
package com.belmonte.usuarios_service.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Schema(description = "Rol de usuario dentro del sistema")
@Entity
@Table(name = "roles")
public class Rol {

    @Schema(description = "Identificador único del rol", example = "1")
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_rol")
    private Long idRol;

    @Schema(description = "Nombre único del rol", example = "ADMINISTRADOR", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "nombre_rol", nullable = false, unique = true, length = 30)
    private String nombreRol;

    @Schema(description = "Descripción de permisos y alcance del rol", example = "Acceso completo a administración del sistema")
    @Column(name = "descripcion", length = 255)
    private String descripcion;

    public Rol() {
    }

    public Long getIdRol() {
        return idRol;
    }

    public void setIdRol(Long idRol) {
        this.idRol = idRol;
    }

    public String getNombreRol() {
        return nombreRol;
    }

    public void setNombreRol(String nombreRol) {
        this.nombreRol = nombreRol;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }
}
