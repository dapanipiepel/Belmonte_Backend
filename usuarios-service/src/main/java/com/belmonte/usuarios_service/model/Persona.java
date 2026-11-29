
package com.belmonte.usuarios_service.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDateTime;

@Schema(description = "Datos de una persona registrada en el sistema")
@Entity
@Table(name = "personas", uniqueConstraints = {
        @UniqueConstraint(name = "uq_personas_documento", columnNames = {"pais_documento_id", "tipo_documento_id", "rut_dni"}),
        @UniqueConstraint(name = "uq_personas_email", columnNames = "email")
})
public class Persona {

    @Schema(description = "Identificador único de la persona (generado automáticamente)", example = "10", accessMode = Schema.AccessMode.READ_ONLY)
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_persona")
    private Long idPersona;

    @Schema(description = "País emisor del documento (enviar al menos idPais)", requiredMode = Schema.RequiredMode.REQUIRED)
    @ManyToOne(optional = false)
    @JoinColumn(name = "pais_documento_id", nullable = false)
    private Pais paisDocumento;

    @Schema(description = "Tipo de documento de identidad (enviar al menos idTipoDocumento)", requiredMode = Schema.RequiredMode.REQUIRED)
    @ManyToOne(optional = false)
    @JoinColumn(name = "tipo_documento_id", nullable = false)
    private TipoDocumento tipoDocumento;

    @Schema(description = "Número de RUT o documento de identidad", example = "12.345.678-5", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "rut_dni", nullable = false, length = 30)
    private String rutDni;

    @Schema(description = "Nombre completo de la persona", example = "María Pérez González", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "nombre_completo", nullable = false, length = 100)
    private String nombreCompleto;

    @Schema(description = "Teléfono de contacto", example = "+56912345678")
    @Column(name = "telefono", length = 20)
    private String telefono;

    @Schema(description = "Correo electrónico único", example = "maria.perez@belmonte.cl", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "email", nullable = false, length = 120)
    private String email;

    @Schema(description = "Fecha y hora de creación del registro", example = "2026-11-29T19:30:00", accessMode = Schema.AccessMode.READ_ONLY)
    @Column(name = "fecha_creacion", nullable = false, updatable = false)
    private LocalDateTime fechaCreacion;

    public Persona() {
    }

    @PrePersist
    public void asignarFechaCreacion() {
        if (fechaCreacion == null) {
            fechaCreacion = LocalDateTime.now();
        }
    }

    public Long getIdPersona() {
        return idPersona;
    }

    public void setIdPersona(Long idPersona) {
        this.idPersona = idPersona;
    }

    public Pais getPaisDocumento() {
        return paisDocumento;
    }

    public void setPaisDocumento(Pais paisDocumento) {
        this.paisDocumento = paisDocumento;
    }

    public TipoDocumento getTipoDocumento() {
        return tipoDocumento;
    }

    public void setTipoDocumento(TipoDocumento tipoDocumento) {
        this.tipoDocumento = tipoDocumento;
    }

    public String getRutDni() {
        return rutDni;
    }

    public void setRutDni(String rutDni) {
        this.rutDni = rutDni;
    }

    public String getNombreCompleto() {
        return nombreCompleto;
    }

    public void setNombreCompleto(String nombreCompleto) {
        this.nombreCompleto = nombreCompleto;
    }

    public String getTelefono() {
        return telefono;
    }

    public void setTelefono(String telefono) {
        this.telefono = telefono;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public LocalDateTime getFechaCreacion() {
        return fechaCreacion;
    }

    public void setFechaCreacion(LocalDateTime fechaCreacion) {
        this.fechaCreacion = fechaCreacion;
    }
}
