package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.BusquedaPasajeroRequest;
import com.belmonte.usuarios_service.dto.PasajeroRequest;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.service.PasajeroIdempotenteService;
import com.belmonte.usuarios_service.service.PasajeroOperacionTransacciones;
import com.belmonte.usuarios_service.service.PasajeroService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/pasajeros")
public class PasajeroController {
    private static final Logger log = LoggerFactory.getLogger(PasajeroController.class);
    private final PasajeroService pasajeros;
    private final PasajeroIdempotenteService operaciones;

    public PasajeroController(PasajeroService pasajeros, PasajeroIdempotenteService operaciones) {
        this.pasajeros = pasajeros;
        this.operaciones = operaciones;
    }

    @PostMapping
    public ResponseEntity<String> crear(
            @Valid @RequestBody PasajeroRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String clave) {
        var resultado = operaciones.crear(clave, IdentidadSesion.actual(), request);
        return ResponseEntity.status(resultado.codigo())
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultado.cuerpo());
    }

    @GetMapping("/operaciones")
    public ResponseEntity<PasajeroOperacionTransacciones.Consulta> consultarOperacion(
            @RequestParam(required = false) String clave) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(operaciones.consultar(clave, IdentidadSesion.actual()));
    }

    @Operation(summary = "Buscar pasajeros por criterio")
    @ApiResponse(responseCode = "200", description = "Resultados paginados de búsqueda de pasajeros",
            content = @Content(mediaType = "application/json",
                    schema = @Schema(implementation = BusquedaPasajeroResponse.class)))
    @PostMapping("/busquedas")
    public ResponseEntity<?> buscar(@Valid @RequestBody BusquedaPasajeroRequest request) {
        var resultado = pasajeros.buscar(IdentidadSesion.actual(), request);
        if (resultado.limitada()) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).cacheControl(CacheControl.noStore())
                    .body(Map.of("error", "Limite de busquedas alcanzado"));
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new BusquedaPasajeroResponse(resultado.pasajeros(), resultado.pagina(), resultado.hayMas()));
    }

    @Schema(description = "Resultado paginado de búsqueda de pasajeros")
    public record BusquedaPasajeroResponse(
            @Schema(description = "Pasajeros encontrados en la página")
            List<PasajeroService.Pasajero> pasajeros,
            @Schema(description = "Número de página actual (base 0)", example = "0")
            int pagina,
            @Schema(description = "Indica si existen más páginas disponibles", example = "false")
            boolean hayMas) {
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> solicitudInvalida() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Datos de pasajero invalidos"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> estadoError(ResponseStatusException exception) {
        String mensaje = exception.getReason() != null ? exception.getReason() : "Error en operacion de pasajeros";
        return ResponseEntity.status(exception.getStatusCode()).cacheControl(CacheControl.noStore())
                .body(Map.of("error", mensaje));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<Map<String, String>> baseDeDatosNoDisponible(DataAccessException exception) {
        log.warn("No se pudo completar la operacion de pasajeros: {}", exception.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore())
                .body(Map.of("error", "Operacion de pasajeros no disponible"));
    }
}
