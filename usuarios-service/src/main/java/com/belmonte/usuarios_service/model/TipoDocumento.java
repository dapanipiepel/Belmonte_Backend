
package com.belmonte.usuarios_service.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Schema(description = "Tipo de documento de identidad")
@Entity
@Table(name = "tipos_documento")
public class TipoDocumento {

    @Schema(description = "Identificador único del tipo de documento", example = "1")
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_tipo_documento")
    private Long idTipoDocumento;

    @Schema(description = "Código corto del tipo de documento", example = "RUT", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "codigo_tipo", nullable = false, unique = true, length = 20)
    private String codigoTipo;

    @Schema(description = "Descripción del tipo de documento", example = "Rol Único Tributario")
    @Column(name = "descripcion", length = 255)
    private String descripcion;

    public TipoDocumento() {
    }

    public Long getIdTipoDocumento() {
        return idTipoDocumento;
    }

    public void setIdTipoDocumento(Long idTipoDocumento) {
        this.idTipoDocumento = idTipoDocumento;
    }

    public String getCodigoTipo() {
        return codigoTipo;
    }

    public void setCodigoTipo(String codigoTipo) {
        this.codigoTipo = codigoTipo;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }
}
