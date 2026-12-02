package com.belmonte.usuarios_service.dto;

import com.belmonte.usuarios_service.model.Usuario;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Resumen de usuario autenticado o registrado")
public record UsuarioResumenResponse(
        @Schema(description = "Identificador único del usuario", example = "1")
        Long idUsuario,
        @Schema(description = "Identificador de la persona asociada", example = "1")
        Long idPersona,
        @Schema(description = "Nombre completo de la persona", example = "Administrador Belmonte")
        String nombreCompleto,
        @Schema(description = "Correo electrónico del usuario", example = "admin@belmonte.cl")
        String email,
        @Schema(description = "Nombre del rol asignado", example = "ADMINISTRADOR")
        String rol,
        @Schema(description = "Estado del usuario (1 = activo, 0 = inactivo)", example = "1")
        Integer activo,
        @Schema(description = "Identificador de la empresa corporativa vinculada al usuario (null si no tiene)", example = "1", nullable = true)
        Long empresaId) {

    public static UsuarioResumenResponse from(Usuario usuario) {
        return new UsuarioResumenResponse(
                usuario.getIdUsuario(),
                usuario.getPersona().getIdPersona(),
                usuario.getPersona().getNombreCompleto(),
                usuario.getPersona().getEmail(),
                usuario.getRol().getNombreRol(),
                usuario.getActivo(),
                usuario.getEmpresa() != null ? usuario.getEmpresa().getIdEmpresa() : null);
    }
}
