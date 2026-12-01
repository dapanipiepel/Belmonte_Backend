package com.belmonte.usuarios_service;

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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
class InternalPagadorHttpTest {

    private static final String INTERNAL_SECRET = "test-internal-pagador-secret-minimum-32-bytes-01";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    private long empresaAId;
    private long empresaBId;
    private long empresaInactivaId;
    private long adminEmpresaAId;
    private long adminEmpresaBId;
    private long adminSinEmpresaId;
    private long adminViaPasajeroEmpresaAId;
    private long adminEmpresaInactivaId;
    private long solicitanteEmpresaAId;
    private long pasajeroA1Id;
    private long pasajeroA2Id;
    private long pasajeroB1Id;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:h2:mem:internalpagadortest;DB_CLOSE_DELAY=-1");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("internal.api.secret", () -> INTERNAL_SECRET);
        registry.add("jwt.secret", () -> "test-internal-pagador-jwt-secret-minimum-32-bytes-01");
    }

    @BeforeEach
    void setup() {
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

        jdbc.update("INSERT INTO empresas (rut_empresa, razon_social, activa) VALUES ('76000001-1', 'Empresa A', 1)");
        jdbc.update("INSERT INTO empresas (rut_empresa, razon_social, activa) VALUES ('76000002-2', 'Empresa B', 1)");
        jdbc.update("INSERT INTO empresas (rut_empresa, razon_social, activa) VALUES ('76000003-3', 'Empresa Inactiva', 0)");
        empresaAId = jdbc.queryForObject("SELECT id_empresa FROM empresas WHERE rut_empresa = '76000001-1'", Long.class);
        empresaBId = jdbc.queryForObject("SELECT id_empresa FROM empresas WHERE rut_empresa = '76000002-2'", Long.class);
        empresaInactivaId = jdbc.queryForObject("SELECT id_empresa FROM empresas WHERE rut_empresa = '76000003-3'", Long.class);

        adminEmpresaAId = crearUsuario(paisId, tipoDocId, "11111111-1", "Admin A", "admin-a@test.cl", rolAdmin, empresaAId);
        adminEmpresaBId = crearUsuario(paisId, tipoDocId, "22222222-2", "Admin B", "admin-b@test.cl", rolAdmin, empresaBId);
        adminSinEmpresaId = crearUsuario(paisId, tipoDocId, "33333333-3", "Admin Sin Empresa", "admin-sin@test.cl", rolAdmin, null);
        adminEmpresaInactivaId = crearUsuario(paisId, tipoDocId, "44444444-4", "Admin Inactiva", "admin-inact@test.cl", rolAdmin, empresaInactivaId);
        solicitanteEmpresaAId = crearUsuario(paisId, tipoDocId, "55555555-5", "Solicitante A", "sol-a@test.cl", rolSolicitante, empresaAId);

        long personaAdminPasajero = crearPersona(paisId, tipoDocId, "66666666-6", "Admin Via Pasajero", "admin-pas@test.cl");
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo, empresa_id) VALUES (?, ?, 'hash', 1, NULL)",
                personaAdminPasajero, rolAdmin);
        adminViaPasajeroEmpresaAId = jdbc.queryForObject(
                "SELECT id_usuario FROM usuarios WHERE persona_id = ?", Long.class, personaAdminPasajero);
        jdbc.update("INSERT INTO pasajeros (persona_id, empresa_id) VALUES (?, ?)", personaAdminPasajero, empresaAId);

        pasajeroA1Id = crearPasajero(paisId, tipoDocId, "77777777-7", "Pasajero A1", "pa1@test.cl", empresaAId);
        pasajeroA2Id = crearPasajero(paisId, tipoDocId, "88888888-8", "Pasajero A2", "pa2@test.cl", empresaAId);
        pasajeroB1Id = crearPasajero(paisId, tipoDocId, "99999999-9", "Pasajero B1", "pb1@test.cl", empresaBId);
    }

    @Test
    void autorizaAdministradorDeLaEmpresaCorrespondiente() throws Exception {
        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminEmpresaAId + ",\"pasajeroIds\":[" + pasajeroA1Id + "," + pasajeroA2Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.autorizado").value(true))
                .andExpect(jsonPath("$.empresaId").value(empresaAId));

        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminViaPasajeroEmpresaAId + ",\"pasajeroIds\":[" + pasajeroA1Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(true))
                .andExpect(jsonPath("$.empresaId").value(empresaAId));
    }

    @Test
    void rechazaEmpresaDistintaSinEmpresaInactivaRolNoAdminYSecretoInvalido() throws Exception {
        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminEmpresaBId + ",\"pasajeroIds\":[" + pasajeroA1Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(false));

        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminEmpresaAId + ",\"pasajeroIds\":[" + pasajeroA1Id + "," + pasajeroB1Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(false));

        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminSinEmpresaId + ",\"pasajeroIds\":[" + pasajeroA1Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(false));

        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminEmpresaInactivaId + ",\"pasajeroIds\":[" + pasajeroA1Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(false));

        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", INTERNAL_SECRET)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + solicitanteEmpresaAId + ",\"pasajeroIds\":[" + pasajeroA1Id + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.autorizado").value(false));

        mvc.perform(post("/internal/pagos/autorizar-empresa")
                        .header("X-Belmonte-Internal-Secret", "secreto-invalido")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuarioId\":" + adminEmpresaAId + ",\"pasajeroIds\":[" + pasajeroA1Id + "]}"))
                .andExpect(status().isForbidden());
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
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo, empresa_id) VALUES (?, ?, 'hash', 1, ?)",
                personaId, rolId, empresaId);
        return jdbc.queryForObject("SELECT id_usuario FROM usuarios WHERE persona_id = ?", Long.class, personaId);
    }

    private long crearPasajero(long paisId, long tipoDocId, String rut, String nombre, String email, long empresaId) {
        long personaId = crearPersona(paisId, tipoDocId, rut, nombre, email);
        jdbc.update("INSERT INTO pasajeros (persona_id, empresa_id) VALUES (?, ?)", personaId, empresaId);
        return jdbc.queryForObject("SELECT id_pasajero FROM pasajeros WHERE persona_id = ?", Long.class, personaId);
    }
}
