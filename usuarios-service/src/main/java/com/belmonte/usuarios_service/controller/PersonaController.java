
package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.PaginaPersonas;
import com.belmonte.usuarios_service.dto.PersonaDetalle;
import com.belmonte.usuarios_service.dto.PersonaResumen;
import com.belmonte.usuarios_service.model.Persona;
import com.belmonte.usuarios_service.service.PersonaService;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/personas")
public class PersonaController {

    private final PersonaService personaService;

    public PersonaController(PersonaService personaService) {
        this.personaService = personaService;
    }

    @GetMapping
    public ResponseEntity<?> listarPersonas(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String nombre,
            @RequestParam(required = false) String email,
            @RequestParam(required = false) String documento,
            @RequestParam(required = false) Long paisDocumentoId,
            @RequestParam(required = false) Long tipoDocumentoId,
            @RequestParam(required = false) Boolean conUsuario,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano) {
        if (pagina == null && tamano == null) {
            List<PersonaResumen> resultado = personaService.listar(
                            q, nombre, email, documento, paisDocumentoId, tipoDocumentoId, conUsuario)
                    .stream()
                    .map(PersonaResumen::from)
                    .toList();
            return ResponseEntity.ok()
                    .cacheControl(CacheControl.noStore())
                    .body(resultado);
        }
        int paginaEfectiva = pagina != null ? pagina : 0;
        int tamanoEfectivo = tamano != null ? tamano : PersonaService.TAMANO_DEFECTO;
        Page<Persona> resultado = personaService.listarPaginado(
                q, nombre, email, documento, paisDocumentoId, tipoDocumentoId, conUsuario,
                paginaEfectiva, tamanoEfectivo);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(PaginaPersonas.from(resultado));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PersonaDetalle> detallePersona(@PathVariable Long id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(PersonaDetalle.from(personaService.buscar(id)));
    }

    @PostMapping
    public ResponseEntity<Persona> crearPersona(@RequestBody Persona persona) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(personaService.crearPersona(persona));
    }
}
