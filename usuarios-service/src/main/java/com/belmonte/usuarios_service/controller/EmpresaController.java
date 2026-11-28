package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.EmpresaEstadoRequest;
import com.belmonte.usuarios_service.dto.EmpresaRequest;
import com.belmonte.usuarios_service.model.Empresa;
import com.belmonte.usuarios_service.security.IdentidadSesion;
import com.belmonte.usuarios_service.service.EmpresaIdempotenteService;
import com.belmonte.usuarios_service.service.EmpresaOperacionTransacciones;
import com.belmonte.usuarios_service.service.EmpresaService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/empresas")
public class EmpresaController {
    private final EmpresaService empresas;
    private final EmpresaIdempotenteService operaciones;

    public EmpresaController(EmpresaService empresas, EmpresaIdempotenteService operaciones) {
        this.empresas = empresas;
        this.operaciones = operaciones;
    }

    @GetMapping
    public ResponseEntity<?> listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String rut,
            @RequestParam(required = false) String razonSocial,
            @RequestParam(required = false) Boolean soloActivas,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano) {
        boolean filtrarActivas = soloActivas == null || soloActivas;
        if (!filtrarActivas && !esAdministrador()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo administradores pueden listar empresas inactivas");
        }
        if (pagina == null && tamano == null) {
            List<EmpresaResumen> resultado = empresas.listar(q, rut, razonSocial, filtrarActivas).stream()
                    .map(EmpresaResumen::from)
                    .toList();
            return ResponseEntity.ok(resultado);
        }
        int paginaEfectiva = pagina != null ? pagina : 0;
        int tamanoEfectivo = tamano != null ? tamano : EmpresaService.TAMANO_DEFECTO;
        Page<Empresa> resultado = empresas.listarPaginado(
                q, rut, razonSocial, filtrarActivas, paginaEfectiva, tamanoEfectivo);
        return ResponseEntity.ok(PaginaEmpresas.from(resultado));
    }

    @GetMapping("/operaciones")
    public ResponseEntity<EmpresaOperacionTransacciones.Consulta> consultarOperacion(@RequestParam String clave) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(operaciones.consultar(clave, identidad().usuarioId()));
    }

    @GetMapping("/{id}")
    public EmpresaDetalle detalle(@PathVariable Long id) {
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empresa invalida");
        }
        return EmpresaDetalle.from(empresas.buscar(id));
    }

    @PostMapping
    public ResponseEntity<String> crear(
            @Valid @RequestBody EmpresaRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String clave) {
        var resultado = operaciones.crear(clave, identidad().usuarioId(), request);
        return ResponseEntity.status(resultado.codigo())
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultado.cuerpo());
    }

    @PutMapping("/{id}")
    public ResponseEntity<String> editar(
            @PathVariable Long id,
            @Valid @RequestBody EmpresaRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String clave) {
        var resultado = operaciones.editar(clave, identidad().usuarioId(), id, request);
        return ResponseEntity.status(resultado.codigo())
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultado.cuerpo());
    }

    @PatchMapping("/{id}/estado")
    public ResponseEntity<String> cambiarEstado(
            @PathVariable Long id,
            @Valid @RequestBody EmpresaEstadoRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String clave) {
        var resultado = operaciones.cambiarEstado(clave, identidad().usuarioId(), id, request);
        return ResponseEntity.status(resultado.codigo())
                .contentType(MediaType.APPLICATION_JSON)
                .body(resultado.cuerpo());
    }

    private IdentidadSesion identidad() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getDetails() instanceof IdentidadSesion identidad)
                || identidad.usuarioId() == null || identidad.usuarioId() <= 0
                || identidad.sesionId() == null || identidad.sesionId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Identidad de usuario invalida");
        }
        return identidad;
    }

    private boolean esAdministrador() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMINISTRADOR"::equals);
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> solicitudInvalida() {
        return ResponseEntity.badRequest().body(Map.of("error", "Datos de empresa invalidos"));
    }

    public record EmpresaResumen(Long idEmpresa, String rutEmpresa, String razonSocial, boolean activa) {
        static EmpresaResumen from(Empresa empresa) {
            return new EmpresaResumen(empresa.getIdEmpresa(), empresa.getRutEmpresa(),
                    empresa.getRazonSocial(), empresa.isActiva());
        }
    }

    public record PaginaEmpresas(
            List<EmpresaResumen> empresas,
            int pagina,
            int tamano,
            long total,
            int totalPaginas,
            boolean hayMas) {
        static PaginaEmpresas from(Page<Empresa> page) {
            return new PaginaEmpresas(
                    page.getContent().stream().map(EmpresaResumen::from).toList(),
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    page.getTotalPages(),
                    page.hasNext());
        }
    }

    public record EmpresaDetalle(Long idEmpresa, String rutEmpresa, String razonSocial,
            String telefono, String email, boolean activa) {
        static EmpresaDetalle from(Empresa empresa) {
            return new EmpresaDetalle(empresa.getIdEmpresa(), empresa.getRutEmpresa(), empresa.getRazonSocial(),
                    empresa.getTelefono(), empresa.getEmail(), empresa.isActiva());
        }
    }
}
