package com.belmonte.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "springdoc.swagger-ui.enabled", havingValue = "true")
public class SwaggerRoutesConfig {

    @Bean
    public RouteLocator swaggerRouteLocator(
            RouteLocatorBuilder builder,
            @Value("${USUARIOS_SERVICE_URI}") String usuariosUri,
            @Value("${VEHICULOS_SERVICE_URI}") String vehiculosUri,
            @Value("${VIAJES_SERVICE_URI}") String viajesUri) {
        return builder.routes()
                .route("usuarios-openapi", r -> r.path("/v3/api-docs/usuarios")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(usuariosUri))
                .route("vehiculos-openapi", r -> r.path("/v3/api-docs/vehiculos")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(vehiculosUri))
                .route("viajes-openapi", r -> r.path("/v3/api-docs/viajes")
                        .filters(f -> f.setPath("/v3/api-docs"))
                        .uri(viajesUri))
                .build();
    }
}
