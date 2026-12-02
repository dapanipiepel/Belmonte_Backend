package com.belmonte.usuarios_service;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class UsuarioEmpresaHttpTest {

    private static final String INTERNAL_SECRET = "test-usuario-empresa-internal-secret-min-32-bytes";
    private static final String PASSWORD = "ClaveSegura123!";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper json;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    private long empresaAId;
    private long empresaBId;
    private long empresaInactivaId;
    private long adminId;
    private long solicitanteId;
    private long pasajeroAId;
    private String adminToken;
    private String solicitanteToken;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:usuarioempresatest;DB_CLOSE_DELAY=-1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("internal.api.secret", () -> INTERNAL_SECRET);
        registry.add("jwt.secret", () -> "test-usuario-empresa-jwt-secret-minimum-32-bytes");
    }

    @BeforeEach
    void setup() throws Exception {
        jdbc.update("DELETE FROM pasajeros");
        jdbc.update("DELETE FROM sesiones_usuario");
        jdbc.update("DELETE FROM usuarios");
        jdbc.update("DELETE FROM personas");
        jdbc.update("DELETE FROM empresas");
        jdbc.update("DELETE FROM roles");
        jdbc.update("DELETE FROM tipos_documento");
        jdbc.update("DELETE FROM paises");

        jdbc.update("INSERT INTO paises (nombre_pais) VALUES ('Chile')");
        long paisId = jdbc.queryForObject("SELECT id_pais FROM paises WHERE nombre_pais = 'Chile'", Long.class);
        jdbc.update("INSERT INTO tipos_documento (codigo_tipo) VALUES ('RUT')");
        long tipoDocId = jdbc.queryForObject("SELECT id_tipo_documento FROM tipos_documento WHERE codigo_tipo = 'RUT'", Long.class);

        jdbc.update("INSERT INTO roles (nombre_rol) VALUES ('ADMINISTRADOR')");
        jdbc.update("INSERT INTO roles (nombre_rol) VALUES ('SOLICITANTE')");
        long rolAdmin = jdbc.queryForObject("SELECT id_rol FROM roles WHERE nombre_rol = 'ADMINISTRADOR'", Long.class);
        long rolSolicitante = jdbc.queryForObject("SELECT id_rol FROM roles WHERE nombre_rol = 'SOLICITANTE'", Long.class);

        jdbc.update("INSERT INTO empresas (rut_empresa, razon_social, activa) VALUES ('76100001-1', 'Empresa Alfa', 1)");
        jdbc.update("INSERT INTO empresas (rut_empresa, razon_social, activa) VALUES ('76100002-2', 'Empresa Beta', 1)");
        jdbc.update("INSERT INTO empresas (rut_empresa, razon_social, activa) VALUES ('76100003-3', 'Empresa Inactiva', 0)");
        empresaAId = jdbc.queryForObject("SELECT id_empresa FROM empresas WHERE rut_empresa = '76100001-1'", Long.class);
        empresaBId = jdbc.queryForObject("SELECT id_empresa FROM empresas WHERE rut_empresa = '76100002-2'", Long.class);
        empresaInactivaId = jdbc.queryForObject("SELECT id_empresa FROM empresas WHERE rut_empresa = '76100003-3'", Long.class);

        adminId = crearUsuario(paisId, tipoDocId, "11111111-1", "Admin Prueba", "admin@test.cl", rolAdmin, null);
        solicitanteId = crearUsuario(paisId, tipoDocId, "22222222-2", "Solicitante Prueba", "sol@test.cl", rolSolicitante, null);

        long personaPasajero = crearPersona(paisId, tipoDocId, "33333333-3", "Pasajero Alfa", "pas@test.cl");
        jdbc.update("INSERT INTO pasajeros (persona_id, empresa_id) VALUES (?, ?)", personaPasajero, empresaAId);
        pasajeroAId = jdbc.queryForObject("SELECT id_pasajero FROM pasajeros WHERE persona_id = ?", Long.class, personaPasajero);

        adminToken = login("admin@test.cl");
        solicitanteToken = login("sol@test.cl");
    }

    @Test
    void asignaActualizaDesvinculaEmpresaYExponeEnListadoLoginYAutorizacionInterna() throws Exception {
        // Inicialmente empresaId es null en GET /api/usuarios
        mvc.perform(get("/api/usuarios").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$[?(@.idUsuario==" + adminId + ")].empresaId").value(org.hamcrest.Matchers.contains(nullValue())));

        // Asignar empresaA al admin
        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaAId + "}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.idUsuario").value(adminId))
                .andExpect(jsonPath("$.empresaId").value(empresaAId));

        // Verificar que GET /api/usuarios expone empresaId actualizado
        mvc.perform(get("/api/usuarios").header(HttpHeaders.AUTHORIZATION, adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.idUsuario==" + adminId + ")].empresaId").value(org.hamcrest.Matchers.contains((int) empresaAId)));

        // Verificar que login tambien expone usuario.empresaId
        mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@test.cl\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usuario.empresaId").value(empresaAId));

        // Verificar compatibilidad directa con InternalPagadorController
        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminId + ",\"pasajeroIds\":[" + pasajeroAId + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(true))
                .andExpect(jsonPath("$.empresaId").value(empresaAId));

        // Actualizar a empresaB
        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaBId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empresaId").value(empresaBId));

        // Desvincular empresa (empresaId = null)
        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.empresaId").value(nullValue()));
    }

    @Test
    void validaPermisosYErroresDeDominioEnPatchEmpresa() throws Exception {
        // Sin autenticacion -> 401
        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaAId + "}"))
                .andExpect(status().isUnauthorized());

        // Rol no administrador -> 403
        mvc.perform(patch("/api/usuarios/{id}/empresa", solicitanteId)
                        .header(HttpHeaders.AUTHORIZATION, solicitanteToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaAId + "}"))
                .andExpect(status().isForbidden());

        // Usuario inexistente -> 404
        mvc.perform(patch("/api/usuarios/{id}/empresa", 999999L)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaAId + "}"))
                .andExpect(status().isNotFound());

        // Empresa inexistente -> 404
        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":999999}"))
                .andExpect(status().isNotFound());

        // Empresa inactiva -> 409
        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaInactivaId + "}"))
                .andExpect(status().isConflict());

        // IDs invalidos -> 400
        mvc.perform(patch("/api/usuarios/{id}/empresa", 0)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":" + empresaAId + "}"))
                .andExpect(status().isBadRequest());

        mvc.perform(patch("/api/usuarios/{id}/empresa", adminId)
                        .header(HttpHeaders.AUTHORIZATION, adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"empresaId\":0}"))
                .andExpect(status().isBadRequest());
    }

    private long crearPersona(long paisId, long tipoDocId, String rut, String nombre, String email) {
        jdbc.update(
                "INSERT INTO personas (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, fecha_creacion) "
                        + "VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)",
                paisId, tipoDocId, rut, nombre, email);
        return jdbc.queryForObject("SELECT id_persona FROM personas WHERE email = ?", Long.class, email);
    }

    private long crearUsuario(long paisId, long tipoDocId, String rut, String nombre, String email, long rolId, Long empresaId) {
        long personaId = crearPersona(paisId, tipoDocId, rut, nombre, email);
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo, empresa_id) VALUES (?, ?, ?, 1, ?)",
                personaId, rolId, encoder.encode(PASSWORD), empresaId);
        return jdbc.queryForObject("SELECT id_usuario FROM usuarios WHERE persona_id = ?", Long.class, personaId);
    }

    private String login(String email) throws Exception {
        String body = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(body).get("accessToken").asText();
    }
}
