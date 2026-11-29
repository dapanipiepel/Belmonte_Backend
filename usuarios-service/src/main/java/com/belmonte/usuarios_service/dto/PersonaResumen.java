package com.belmonte.usuarios_service.dto;

import com.belmonte.usuarios_service.model.Persona;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

@Schema(description = "Resumen de una persona con documento enmascarado")
public record PersonaResumen(
        @Schema(description = "ID de la persona", example = "10") Long idPersona,
        @Schema(description = "Nombre completo", example = "María Pérez González") String nombreCompleto,
        @Schema(description = "Correo electrónico", example = "maria.perez@belmonte.cl") String email,
        @Schema(description = "ID del país emisor", example = "1") Long paisDocumentoId,
        @Schema(description = "Nombre del país emisor", example = "Chile") String paisDocumento,
        @Schema(description = "ID del tipo de documento", example = "1") Long tipoDocumentoId,
        @Schema(description = "Código del tipo de documento", example = "RUT") String tipoDocumento,
        @Schema(description = "Documento enmascarado", example = "********78-5") String documentoEnmascarado,
        @Schema(description = "Fecha de creación", example = "2026-11-29T19:30:00") LocalDateTime fechaCreacion) {

    public static PersonaResumen from(Persona persona) {
        return new PersonaResumen(
                persona.getIdPersona(),
                persona.getNombreCompleto(),
                persona.getEmail(),
                persona.getPaisDocumento().getIdPais(),
                persona.getPaisDocumento().getNombrePais(),
                persona.getTipoDocumento().getIdTipoDocumento(),
                persona.getTipoDocumento().getCodigoTipo(),
                enmascararDocumento(persona.getRutDni()),
                persona.getFechaCreacion());
    }

    public static String enmascararDocumento(String documento) {
        if (documento == null || documento.isBlank()) {
            return "";
        }
        String limpio = documento.trim();
        int longitud = limpio.length();
        if (longitud <= 4) {
            return "****";
        }
        int visibles = longitud <= 6 ? 2 : 4;
        return "*".repeat(longitud - visibles) + limpio.substring(longitud - visibles);
    }

    @Override
    public String toString() {
        return "PersonaResumen[idPersona=" + idPersona + ", paisDocumentoId=" + paisDocumentoId
                + ", tipoDocumentoId=" + tipoDocumentoId + "]";
    }
}
