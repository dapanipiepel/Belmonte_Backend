package com.belmonte.usuarios_service.security;

import com.belmonte.usuarios_service.repository.SesionUsuarioRepository;
import com.belmonte.usuarios_service.service.JwtService;
import com.belmonte.usuarios_service.service.RelojBaseDatos;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.dao.DataAccessException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import org.springframework.http.HttpMethod;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private final JwtService jwtService;
    private final SesionUsuarioRepository sesionRepository;
    private final RelojBaseDatos reloj;

    public JwtAuthenticationFilter(JwtService jwtService,
                                   SesionUsuarioRepository sesionRepository, RelojBaseDatos reloj) {
        this.jwtService = jwtService;
        this.sesionRepository = sesionRepository;
        this.reloj = reloj;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");

        if (authorization != null && authorization.startsWith("Bearer ")) {
            try {
                String token = authorization.substring(7);
                Instant ahora = reloj.ahora().toInstant();
                Claims claims = jwtService.parseToken(token, ahora);
                String sessionId = claims.get("sessionId", String.class);
                if (sessionId == null || sessionId.isBlank()) throw new JwtException("Sesion ausente");

                var session = sesionRepository
                        .findActivaResumen(sessionId)
                        .filter(item -> item.vigenteEn(ahora))
                        .orElse(null);

                Long sessionUserId = session == null ? null : session.getUsuarioId();
                if (sessionUserId == null && esReintentoRenovacion(request)) {
                    sessionUserId = sesionRepository.findSesionRenovadaActiva(sessionId,
                                    reloj.ahora())
                            .map(SesionUsuarioRepository.SesionRenovada::getUsuarioId)
                            .orElse(null);
                }

                if (sessionUserId != null) {
                    @SuppressWarnings("unchecked")
                    List<String> roles = claims.get("roles", List.class);
                    if (roles == null) throw new JwtException("Roles ausentes");
                    var authorities = roles.stream()
                            .map(role -> new SimpleGrantedAuthority("ROLE_" + role))
                            .toList();

                    var authentication = new UsernamePasswordAuthenticationToken(
                            claims.getSubject(),
                            null,
                            authorities
                    );
                    Object usuarioId = claims.get("usuarioId");
                    Long id = null;
                    if (usuarioId instanceof Integer value) id = value.longValue();
                    else if (usuarioId instanceof Long value) id = value;
                    if (id != null && id > 0 && id.equals(sessionUserId)) {
                        var vencimiento = claims.getExpiration() == null ? null
                                : claims.getExpiration().toInstant().atOffset(ZoneOffset.UTC);
                        authentication.setDetails(new IdentidadSesion(id, sessionId, vencimiento));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    }

                }
            } catch (DataAccessException exception) {
                SecurityContextHolder.clearContext();
                log.warn("No se pudo consultar la sesion o el reloj de base de datos: {}",
                        exception.getClass().getSimpleName());
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                response.setHeader("Cache-Control", "no-store");
                response.setCharacterEncoding("UTF-8");
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"Validacion de sesion no disponible\"}");
                return;
            } catch (JwtException | IllegalArgumentException | ClassCastException exception) {
                SecurityContextHolder.clearContext();
            }
        }

        filterChain.doFilter(request, response);
    }

    private boolean esReintentoRenovacion(HttpServletRequest request) {
        String ruta = "/api/auth/renovar";
        String uriEsperada = request.getContextPath() + ruta;
        return HttpMethod.POST.matches(request.getMethod())
                && (ruta.equals(request.getServletPath()) || uriEsperada.equals(request.getRequestURI()));
    }
}
