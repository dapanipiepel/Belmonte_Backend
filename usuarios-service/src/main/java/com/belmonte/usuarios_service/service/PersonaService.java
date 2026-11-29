
package com.belmonte.usuarios_service.service;

import com.belmonte.usuarios_service.model.Pais;
import com.belmonte.usuarios_service.model.Persona;
import com.belmonte.usuarios_service.model.TipoDocumento;
import com.belmonte.usuarios_service.model.Usuario;
import com.belmonte.usuarios_service.repository.PaisRepository;
import com.belmonte.usuarios_service.repository.PersonaRepository;
import com.belmonte.usuarios_service.repository.TipoDocumentoRepository;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PersonaService {
    public static final int TAMANO_DEFECTO = 20;
    public static final int TAMANO_MAXIMO = 50;
    private static final int MAX_FILTRO_GENERAL = 150;
    private static final int MAX_FILTRO_NOMBRE = 100;
    private static final int MAX_FILTRO_EMAIL = 120;
    private static final int MAX_FILTRO_DOCUMENTO = 30;
    private static final Sort ORDEN_LISTADO = Sort.by(
            Sort.Order.asc("nombreCompleto"),
            Sort.Order.asc("idPersona"));

    private final PersonaRepository personaRepository;
    private final PaisRepository paisRepository;
    private final TipoDocumentoRepository tipoDocumentoRepository;

    public PersonaService(
            PersonaRepository personaRepository,
            PaisRepository paisRepository,
            TipoDocumentoRepository tipoDocumentoRepository) {
        this.personaRepository = personaRepository;
        this.paisRepository = paisRepository;
        this.tipoDocumentoRepository = tipoDocumentoRepository;
    }

    @Transactional(readOnly = true)
    public List<Persona> listarPersonas() {
        return personaRepository.findAllByOrderByNombreCompletoAscIdPersonaAsc();
    }

    @Transactional(readOnly = true)
    public List<Persona> listar(
            String q,
            String nombre,
            String email,
            String documento,
            Long paisDocumentoId,
            Long tipoDocumentoId,
            Boolean conUsuario) {
        Specification<Persona> filtro = crearFiltro(
                q, nombre, email, documento, paisDocumentoId, tipoDocumentoId, conUsuario);
        if (filtro == null) {
            return personaRepository.findAllByOrderByNombreCompletoAscIdPersonaAsc();
        }
        return personaRepository.findAll(filtro, ORDEN_LISTADO);
    }

    @Transactional(readOnly = true)
    public Page<Persona> listarPaginado(
            String q,
            String nombre,
            String email,
            String documento,
            Long paisDocumentoId,
            Long tipoDocumentoId,
            Boolean conUsuario,
            int pagina,
            int tamano) {
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parametros de paginacion invalidos");
        }
        Specification<Persona> filtro = crearFiltro(
                q, nombre, email, documento, paisDocumentoId, tipoDocumentoId, conUsuario);
        PageRequest pageable = PageRequest.of(pagina, tamano, ORDEN_LISTADO);
        return filtro == null ? personaRepository.findAll(pageable) : personaRepository.findAll(filtro, pageable);
    }

    @Transactional(readOnly = true)
    public Persona buscar(Long id) {
        if (id == null || id <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Persona invalida");
        }
        return personaRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Persona no encontrada"));
    }

    public Persona crearPersona(Persona persona) {

        if (persona.getIdPersona() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se permite indicar el ID al crear una persona");
        }

        if (persona.getNombreCompleto() == null
                || persona.getNombreCompleto().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El nombre completo es obligatorio");
        }

        if (persona.getRutDni() == null
                || persona.getRutDni().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El RUT o DNI es obligatorio");
        }

        if (persona.getEmail() == null
                || persona.getEmail().isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "El correo electronico es obligatorio");
        }

        if (personaRepository.existsByEmail(persona.getEmail())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Ya existe una persona con ese correo");
        }

        if (persona.getPaisDocumento() == null
                || persona.getPaisDocumento().getIdPais() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Debe indicar el pais del documento");
        }

        if (persona.getTipoDocumento() == null
                || persona.getTipoDocumento().getIdTipoDocumento() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Debe indicar el tipo de documento");
        }

        Pais pais = paisRepository.findById(
                persona.getPaisDocumento().getIdPais()
        ).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Pais no encontrado"));

        TipoDocumento tipoDocumento =
                tipoDocumentoRepository.findById(
                        persona.getTipoDocumento()
                                .getIdTipoDocumento()
                ).orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Tipo de documento no encontrado"));

        persona.setPaisDocumento(pais);
        persona.setTipoDocumento(tipoDocumento);

        return personaRepository.save(persona);
    }

    private Specification<Persona> crearFiltro(
            String q,
            String nombre,
            String email,
            String documento,
            Long paisDocumentoId,
            Long tipoDocumentoId,
            Boolean conUsuario) {
        String qLimpio = validarFiltro(q, MAX_FILTRO_GENERAL);
        String nombreLimpio = validarFiltro(nombre, MAX_FILTRO_NOMBRE);
        String emailLimpio = validarFiltro(email, MAX_FILTRO_EMAIL);
        String documentoLimpio = validarFiltro(documento, MAX_FILTRO_DOCUMENTO);
        validarIdOpcional(paisDocumentoId, "paisDocumentoId");
        validarIdOpcional(tipoDocumentoId, "tipoDocumentoId");

        if (qLimpio == null && nombreLimpio == null && emailLimpio == null && documentoLimpio == null
                && paisDocumentoId == null && tipoDocumentoId == null && conUsuario == null) {
            return null;
        }

        return (root, query, cb) -> {
            List<Predicate> predicados = new ArrayList<>();
            if (qLimpio != null) {
                String patronTexto = patronLike(qLimpio);
                Predicate porNombre = cb.like(cb.lower(root.get("nombreCompleto")), patronTexto, '!');
                Predicate porEmail = cb.like(cb.lower(root.get("email")), patronTexto, '!');
                Predicate porDocumento = predicadoDocumento(root, cb, qLimpio);
                predicados.add(cb.or(porNombre, porEmail, porDocumento));
            }
            if (nombreLimpio != null) {
                predicados.add(cb.like(cb.lower(root.get("nombreCompleto")), patronLike(nombreLimpio), '!'));
            }
            if (emailLimpio != null) {
                predicados.add(cb.like(cb.lower(root.get("email")), patronLike(emailLimpio), '!'));
            }
            if (documentoLimpio != null) {
                predicados.add(predicadoDocumento(root, cb, documentoLimpio));
            }
            if (paisDocumentoId != null) {
                predicados.add(cb.equal(root.get("paisDocumento").get("idPais"), paisDocumentoId));
            }
            if (tipoDocumentoId != null) {
                predicados.add(cb.equal(root.get("tipoDocumento").get("idTipoDocumento"), tipoDocumentoId));
            }
            if (conUsuario != null) {
                Subquery<Long> subconsulta = query.subquery(Long.class);
                Root<Usuario> usuario = subconsulta.from(Usuario.class);
                subconsulta.select(usuario.get("idUsuario"))
                        .where(cb.equal(usuario.get("persona"), root));
                predicados.add(conUsuario ? cb.exists(subconsulta) : cb.not(cb.exists(subconsulta)));
            }
            return cb.and(predicados.toArray(Predicate[]::new));
        };
    }

    private Predicate predicadoDocumento(
            Root<Persona> root,
            jakarta.persistence.criteria.CriteriaBuilder cb,
            String valor) {
        String docLimpio = NormalizadorPasajero.limpiarDocumentoParaBusqueda(valor);
        Predicate directo = cb.like(cb.lower(root.get("rutDni")), patronLike(valor), '!');
        if (docLimpio.isEmpty()) {
            return directo;
        }
        Expression<String> sinPuntos = cb.function("REPLACE", String.class,
                root.get("rutDni"), cb.literal("."), cb.literal(""));
        Expression<String> normalizado = cb.function("REPLACE", String.class,
                sinPuntos, cb.literal(" "), cb.literal(""));
        Predicate porNormalizado = cb.like(cb.lower(normalizado), patronLike(docLimpio), '!');
        return cb.or(directo, porNormalizado);
    }

    private String validarFiltro(String valor, int maxLongitud) {
        if (valor == null) {
            return null;
        }
        String trimmed = valor.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > maxLongitud) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Filtro de persona demasiado largo");
        }
        return trimmed;
    }

    private void validarIdOpcional(Long valor, String campo) {
        if (valor != null && valor <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parametro invalido: " + campo);
        }
    }

    private String patronLike(String valor) {
        String escapado = valor.toLowerCase(Locale.ROOT)
                .replace("!", "!!")
                .replace("%", "!%")
                .replace("_", "!_");
        return "%" + escapado + "%";
    }
}
