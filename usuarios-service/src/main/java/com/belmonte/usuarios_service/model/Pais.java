
package com.belmonte.usuarios_service.model;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Table;

@Schema(description = "País emisor de documento de identidad")
@Entity
@Table(name = "paises")
public class Pais {

    @Schema(description = "Identificador único del país", example = "1")
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_pais")
    private Long idPais;

    @Schema(description = "Nombre del país", example = "Chile", requiredMode = Schema.RequiredMode.REQUIRED)
    @Column(name = "nombre_pais", nullable = false, unique = true, length = 100)
    private String nombrePais;

    public Pais() {
    }

    public Long getIdPais() {
        return idPais;
    }

    public void setIdPais(Long idPais) {
        this.idPais = idPais;
    }

    public String getNombrePais() {
        return nombrePais;
    }

    public void setNombrePais(String nombrePais) {
        this.nombrePais = nombrePais;
    }
}
