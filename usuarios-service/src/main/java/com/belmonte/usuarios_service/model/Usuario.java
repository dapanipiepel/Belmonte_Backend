
package com.belmonte.usuarios_service.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

@Schema(description = "Datos para registrar un usuario asociado a una persona y un rol")
@Entity
@Table(name = "usuarios")
public class Usuario {

    @Schema(description = "Identificador único del usuario", example = "2", accessMode = Schema.AccessMode.READ_ONLY)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_usuario")
    private Long idUsuario;

    @Schema(description = "Persona asociada (enviar al menos idPersona)", requiredMode = Schema.RequiredMode.REQUIRED)
    @OneToOne(optional = false)
    @JoinColumn(name = "persona_id", nullable = false, unique = true)
    private Persona persona;

    @Schema(description = "Rol asignado (enviar al menos idRol)", requiredMode = Schema.RequiredMode.REQUIRED)
    @ManyToOne(optional = false)
    @JoinColumn(name = "rol_id", nullable = false)
    private Rol rol;

    @Schema(description = "Contraseña inicial en texto plano (se almacena con BCrypt)", example = "ClaveSegura123!", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @Schema(description = "Estado del usuario (1 = activo, 0 = inactivo)", example = "1")
    @Column(name = "activo", nullable = false)
    private Integer activo = 1;

    @Schema(description = "Empresa corporativa vinculada al usuario (opcional)")
    @ManyToOne
    @JoinColumn(name = "empresa_id")
    private Empresa empresa;

    public Usuario() {
    }

    public Long getIdUsuario() {
        return idUsuario;
    }

    public void setIdUsuario(Long idUsuario) {
        this.idUsuario = idUsuario;
    }

    public Persona getPersona() {
        return persona;
    }

    public void setPersona(Persona persona) {
        this.persona = persona;
    }

    public Rol getRol() {
        return rol;
    }

    public void setRol(Rol rol) {
        this.rol = rol;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public Integer getActivo() {
        return activo;
    }

    public void setActivo(Integer activo) {
        this.activo = activo;
    }

    public Empresa getEmpresa() {
        return empresa;
    }

    public void setEmpresa(Empresa empresa) {
        this.empresa = empresa;
    }
}
