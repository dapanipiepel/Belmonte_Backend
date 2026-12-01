package com.belmonte.usuarios_service.security;

import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

@Configuration
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Bean
    @Order(1)
    @ConditionalOnProperty(name = "springdoc.api-docs.enabled", havingValue = "true")
    public SecurityFilterChain swaggerSecurityFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .headers(headers -> headers
                        .contentTypeOptions(Customizer.withDefaults())
                        .frameOptions(frame -> frame.deny())
                        .referrerPolicy(referrer -> referrer.policy(
                                ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER))
                        .contentSecurityPolicy(csp -> csp.policyDirectives(
                                "default-src 'none'; frame-ancestors 'none'"))
                        .addHeaderWriter(new StaticHeadersWriter(
                                "Permissions-Policy", "geolocation=(), microphone=(), camera=()")))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint((request, response, authException) -> {
                            response.setStatus(HttpStatus.UNAUTHORIZED.value());
                            response.setHeader("Cache-Control", "no-store");
                            response.setCharacterEncoding("UTF-8");
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"error\":\"No autorizado\"}");
                        })
                        .accessDeniedHandler((request, response, accessDeniedException) -> {
                            response.setStatus(HttpStatus.FORBIDDEN.value());
                            response.setHeader("Cache-Control", "no-store");
                            response.setCharacterEncoding("UTF-8");
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"error\":\"Acceso denegado\"}");
                        }))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/health/liveness",
                                "/actuator/health/readiness").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/actuator/metrics",
                                "/actuator/metrics/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/actuator/**").denyAll()
                        .requestMatchers(HttpMethod.GET, "/api/conductores", "/api/conductores/**")
                            .hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/activar",
                                "/api/auth/recuperacion", "/api/auth/recuperacion/cambiar").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/logout", "/api/auth/renovar").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/auth/sesiones").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/auth/sesiones/revocar-otras").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/auth/sesiones/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/auth/sessions/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/internal/usuarios/*/dispositivos-activos").permitAll()
                        .requestMatchers(HttpMethod.POST, "/internal/dispositivos/desactivar").permitAll()
                        .requestMatchers(HttpMethod.GET, "/internal/conductores/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/internal/comunas/*").permitAll()
                        .requestMatchers(HttpMethod.POST, "/internal/comunas/resolver").permitAll()
                        .requestMatchers(HttpMethod.POST, "/internal/pasajeros/validar").permitAll()
                        .requestMatchers(HttpMethod.POST, "/internal/pagos/autorizar-empresa").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/empresas").hasAnyRole("ADMINISTRADOR", "SOLICITANTE")
                        .requestMatchers(HttpMethod.GET, "/api/empresas/**").hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.POST, "/api/empresas/**").hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.PUT, "/api/empresas/**").hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/empresas/**").hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/pasajeros", "/api/pasajeros/**")
                            .hasAnyRole("ADMINISTRADOR", "SOLICITANTE")
                        .requestMatchers("/api/personas", "/api/personas/**", "/api/roles", "/api/roles/**")
                            .hasRole("ADMINISTRADOR")
                        .requestMatchers("/api/invitaciones", "/api/invitaciones/**").hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.POST, "/api/paises/**", "/api/tipos-documento/**")
                            .hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.POST, "/api/usuarios/**")
                            .hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.GET, "/api/usuarios/**")
                            .hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.PATCH, "/api/usuarios/**")
                            .hasRole("ADMINISTRADOR")
                        .requestMatchers(HttpMethod.DELETE, "/api/usuarios/**")
                            .hasRole("ADMINISTRADOR")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("Autenticacion por formulario no habilitada");
        };
    }
}
