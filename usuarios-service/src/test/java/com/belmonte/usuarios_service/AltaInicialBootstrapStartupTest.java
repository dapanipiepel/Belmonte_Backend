package com.belmonte.usuarios_service;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.belmonte.usuarios_service.service.AltaInicialAdminService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "jwt.secret=test-jwt-secret-not-for-deployment",
        "internal.api.secret=test-internal-api-secret-minimum-32-bytes",
        "spring.datasource.url=jdbc:h2:mem:bootstrapadmintest;DB_CLOSE_DELAY=-1",
        "belmonte.usuarios.alta-directa-habilitada=false",
        "belmonte.bootstrap.admin.habilitado=true",
        "belmonte.bootstrap.admin.email=Admin.Inicial@Belmonte.Cl",
        "belmonte.bootstrap.admin.password=ClaveInicialSegura2026!",
        "belmonte.bootstrap.admin.nombre=Administrador Inicial",
        "belmonte.bootstrap.admin.rut=12.345.678-5",
        "belmonte.bootstrap.admin.pais=Chile",
        "belmonte.bootstrap.admin.tipo-documento=RUT",
        "belmonte.bootstrap.admin.telefono=+56912345678"
})
@AutoConfigureMockMvc
class AltaInicialBootstrapStartupTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private AltaInicialAdminService altaInicial;
    @Autowired private ObjectMapper json;

    @Test
    void bootstrapCreaUnicoAdminAlArranqueYBloqueaAltaDirectaCuandoEstaDeshabilitada() throws Exception {
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM usuarios", Integer.class));
        assertEquals("12345678-5", jdbc.queryForObject(
                "SELECT rut_dni FROM personas WHERE email = 'admin.inicial@belmonte.cl'", String.class));

        // Reejecutar bootstrap no crea otro usuario
        assertEquals(AltaInicialAdminService.Resultado.OMITIDO_YA_EXISTEN_USUARIOS,
                altaInicial.ejecutarSiCorresponde());
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM usuarios", Integer.class));

        // Login con el administrador inicial funciona
        String loginBody = mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"email\":\"admin.inicial@belmonte.cl\",\"password\":\"ClaveInicialSegura2026!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.rol").value("ADMINISTRADOR"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        String token = json.readTree(loginBody).get("accessToken").asString();

        // Con alta-directa-habilitada=false, POST /api/usuarios responde 403
        mvc.perform(post("/api/usuarios").header("Authorization", "Bearer " + token)
                        .contentType("application/json")
                        .content("{\"persona\":{\"idPersona\":1},\"rol\":{\"idRol\":1},\"password\":\"Clave123\"}"))
                .andExpect(status().isForbidden());
    }
}
