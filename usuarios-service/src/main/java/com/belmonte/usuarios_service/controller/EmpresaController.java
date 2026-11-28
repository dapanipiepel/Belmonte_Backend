package com.belmonte.usuarios_service.controller;

import com.belmonte.usuarios_service.dto.EmpresaRequest;
import com.belmonte.usuarios_service.model.Empresa;
import com.belmonte.usuarios_service.service.EmpresaService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/empresas")
public class EmpresaController {
    private final EmpresaService empresas;

    public EmpresaController(EmpresaService empresas) {
        this.empresas = empresas;
    }

    @GetMapping
    public ResponseEntity<?> listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String rut,
            @RequestParam(required = false) String razonSocial,
            @RequestParam(required = false) Integer pagina,
            @RequestParam(required = false) Integer tamano) {
        if (pagina == null && tamano == null) {
            List<EmpresaResumen> resultado = empresas.listar(q, rut, razonSocial).stream()
                    .map(EmpresaResumen::from)
                    .toList();
            return ResponseEntity.ok(resultado);
        }
        int paginaEfectiva = pagina != null ? pagina : 0;
        int tamanoEfectivo = tamano != null ? tamano : EmpresaService.TAMANO_DEFECTO;
        Page<Empresa> resultado = empresas.listarPaginado(q, rut, razonSocial, paginaEfectiva, tamanoEfectivo);
        return ResponseEntity.ok(PaginaEmpresas.from(resultado));
    }

    @GetMapping("/{id}")
    public EmpresaDetalle detalle(@PathVariable Long id) {
        if (id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empresa invalida");
        }
        return EmpresaDetalle.from(empresas.buscar(id));
    }

    @PostMapping
    public ResponseEntity<EmpresaDetalle> crear(@Valid @RequestBody EmpresaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(EmpresaDetalle.from(empresas.crear(request)));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> solicitudInvalida() {
        return ResponseEntity.badRequest().body(Map.of("error", "Datos de empresa invalidos"));
    }

    public record EmpresaResumen(Long idEmpresa, String rutEmpresa, String razonSocial) {
        static EmpresaResumen from(Empresa empresa) {
            return new EmpresaResumen(empresa.getIdEmpresa(), empresa.getRutEmpresa(), empresa.getRazonSocial());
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

    public record EmpresaDetalle(Long idEmpresa, String rutEmpresa, String razonSocial, String telefono, String email) {
        static EmpresaDetalle from(Empresa empresa) {
            return new EmpresaDetalle(empresa.getIdEmpresa(), empresa.getRutEmpresa(), empresa.getRazonSocial(),
                    empresa.getTelefono(), empresa.getEmail());
        }
    }
}
