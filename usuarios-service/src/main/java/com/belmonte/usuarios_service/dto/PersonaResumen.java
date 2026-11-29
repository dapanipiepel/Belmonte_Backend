package com.belmonte.usuarios_service.dto;

import com.belmonte.usuarios_service.model.Persona;
import java.time.LocalDateTime;

public record PersonaResumen(
        Long idPersona,
        String nombreCompleto,
        String email,
        Long paisDocumentoId,
        String paisDocumento,
        Long tipoDocumentoId,
        String tipoDocumento,
        String documentoEnmascarado,
        LocalDateTime fechaCreacion) {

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
