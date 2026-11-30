package com.belmonte.usuarios_service;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "jwt.secret=test-jwt-secret-not-for-deployment",
        "internal.api.secret=test-internal-api-secret-minimum-32-bytes",
        "spring.datasource.url=jdbc:h2:mem:swagger_test;DB_CLOSE_DELAY=-1",
        "springdoc.api-docs.enabled=true",
        "springdoc.swagger-ui.enabled=true"
})
@AutoConfigureMockMvc
class SwaggerEnabledHttpTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void exponeOpenApiYSwaggerUiSinAfectarSeguridadDeApi() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("additionalProperties"))))
                .andExpect(jsonPath("$.info.title").value("Belmonte SPA - Usuarios API"))
                .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
                .andExpect(jsonPath("$.components.schemas.LoginRequest.properties.email.example").value("admin@belmonte.cl"))
                .andExpect(jsonPath("$.components.schemas.LoginRequest.properties.password.example").exists())
                .andExpect(jsonPath("$.components.schemas.AuthSesionResponse.properties.accessToken").exists())
                .andExpect(jsonPath("$.components.schemas.Rol.properties.nombreRol.example").value("ADMINISTRADOR"))
                .andExpect(jsonPath("$.components.schemas.Persona.properties.rutDni.example").value("12.345.678-5"))
                .andExpect(jsonPath("$.paths['/api/auth/login']").exists())
                .andExpect(jsonPath("$.paths['/internal/conductores/{id}']").doesNotExist());

        mvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Content-Security-Policy"))
                .andExpect(content().string(containsString("swagger-ui")));

        mvc.perform(get("/api/usuarios/prueba"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'none'")));
    }
}
