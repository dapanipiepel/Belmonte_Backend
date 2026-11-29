package com.belmonte.usuarios_service.dto;

import com.belmonte.usuarios_service.model.Persona;
import java.time.LocalDateTime;

public record PersonaDetalle(
        Long idPersona,
        String nombreCompleto,
        String email,
        String telefono,
        String rutDni,
        Long paisDocumentoId,
        String paisDocumento,
        Long tipoDocumentoId,
        String tipoDocumento,
        LocalDateTime fechaCreacion) {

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
