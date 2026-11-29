package com.belmonte.usuarios_service.dto;

import com.belmonte.usuarios_service.model.Persona;
import java.util.List;
import org.springframework.data.domain.Page;

public record PaginaPersonas(
        List<PersonaResumen> personas,
        int pagina,
        int tamano,
        long total,
        int totalPaginas,
        boolean hayMas) {

    public static PaginaPersonas from(Page<Persona> page) {
        return new PaginaPersonas(
                page.getContent().stream().map(PersonaResumen::from).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.hasNext());
    }
}
