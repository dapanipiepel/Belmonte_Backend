package com.belmonte.usuarios_service.dto;

import com.belmonte.usuarios_service.model.Persona;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

@Schema(description = "Detalle completo de una persona")
public record PersonaDetalle(
        @Schema(description = "ID de la persona", example = "10") Long idPersona,
        @Schema(description = "Nombre completo", example = "María Pérez González") String nombreCompleto,
        @Schema(description = "Correo electrónico", example = "maria.perez@belmonte.cl") String email,
        @Schema(description = "Teléfono de contacto", example = "+56912345678") String telefono,
        @Schema(description = "RUT o número de documento", example = "12.345.678-5") String rutDni,
        @Schema(description = "ID del país emisor", example = "1") Long paisDocumentoId,
        @Schema(description = "Nombre del país emisor", example = "Chile") String paisDocumento,
        @Schema(description = "ID del tipo de documento", example = "1") Long tipoDocumentoId,
        @Schema(description = "Código del tipo de documento", example = "RUT") String tipoDocumento,
        @Schema(description = "Fecha de creación", example = "2026-11-29T19:30:00") LocalDateTime fechaCreacion) {

    public static PersonaDetalle from(Persona persona) {
        return new PersonaDetalle(
                persona.getIdPersona(),
                persona.getNombreCompleto(),
                persona.getEmail(),
                persona.getTelefono(),
                persona.getRutDni(),
                persona.getPaisDocumento().getIdPais(),
                persona.getPaisDocumento().getNombrePais(),
                persona.getTipoDocumento().getIdTipoDocumento(),
                persona.getTipoDocumento().getCodigoTipo(),
                persona.getFechaCreacion());
    }

    @Override
    public String toString() {
        return "PersonaDetalle[idPersona=" + idPersona + ", paisDocumentoId=" + paisDocumentoId
                + ", tipoDocumentoId=" + tipoDocumentoId + "]";
    }
}
