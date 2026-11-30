package com.belmonte.usuarios_service;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.belmonte.usuarios_service.service.UsuarioService;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "jwt.secret=test-jwt-secret-not-for-deployment",
        "internal.api.secret=test-internal-api-secret-minimum-32-bytes",
        "spring.datasource.url=jdbc:h2:mem:conductoreshttp;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class ConductorHttpTest {
    private static final String PASSWORD = "test-password";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private UsuarioService usuarios;
    @Autowired private PasswordEncoder passwordEncoder;

    private String suffix;
    private long administradorRolId;
    private long solicitanteRolId;
    private long conductorRolId;
    private long paisId;
    private long tipoDocumentoId;

    @BeforeEach
    void prepararDatos() {
        suffix = UUID.randomUUID().toString().substring(0, 8);
        paisId = insertarYObtener("paises", "nombre_pais", "Pais " + suffix, "id_pais");
        tipoDocumentoId = insertarYObtener(
                "tipos_documento", "codigo_tipo", "TD" + suffix, "id_tipo_documento");
        administradorRolId = rolId("ADMINISTRADOR");
        solicitanteRolId = rolId("SOLICITANTE");
        conductorRolId = rolId("CONDUCTOR");
    }

    @Test
    void listaSoloConductoresActivosConDatosMinimosParaAdministrador() throws Exception {
        crearUsuario("admin", administradorRolId, true);
        long activoId = crearUsuario("conductor activo", conductorRolId, true);
        crearUsuario("conductor inactivo", conductorRolId, false);
        crearUsuario("solicitante", solicitanteRolId, true);
        String token = iniciarSesion("admin");

        mvc.perform(get("/api/conductores")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].usuarioId").value(activoId))
                .andExpect(jsonPath("$[0].nombreCompleto").value("conductor activo"))
                .andExpect(jsonPath("$[0].email").doesNotExist())
                .andExpect(jsonPath("$[0].telefono").doesNotExist())
                .andExpect(jsonPath("$[0].numeroDocumento").doesNotExist());
    }

    @Test
    void requiereSesionYRolAdministrador() throws Exception {
        crearUsuario("solicitante", solicitanteRolId, true);
        String token = iniciarSesion("solicitante");

        mvc.perform(get("/api/conductores"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/conductores")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    private long crearUsuario(String nombre, long rolId, boolean activo) {
        String email = nombre.replace(' ', '-') + "-" + suffix + "@example.invalid";
        String documento = UUID.randomUUID().toString().substring(0, 12);
        jdbc.update("""
                INSERT INTO personas
                (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, fecha_creacion)
                VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP)
                """, paisId, tipoDocumentoId, documento, nombre, email);
        Long personaId = jdbc.queryForObject(
                "SELECT id_persona FROM personas WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo) VALUES (?, ?, ?, ?)",
                personaId, rolId, passwordEncoder.encode(PASSWORD), activo ? 1 : 0);
        return jdbc.queryForObject(
                "SELECT id_usuario FROM usuarios WHERE persona_id = ?", Long.class, personaId);
    }

    private String iniciarSesion(String nombre) {
        String email = nombre.replace(' ', '-') + "-" + suffix + "@example.invalid";
        return (String) usuarios.iniciarSesion(email, PASSWORD).get("accessToken");
    }

    private long rolId(String nombre) {
        Integer existente = jdbc.queryForObject(
                "SELECT COUNT(*) FROM roles WHERE nombre_rol = ?", Integer.class, nombre);
        if (existente == null || existente == 0) {
            jdbc.update("INSERT INTO roles (nombre_rol) VALUES (?)", nombre);
        }
        return jdbc.queryForObject(
                "SELECT id_rol FROM roles WHERE nombre_rol = ?", Long.class, nombre);
    }

    private long insertarYObtener(String tabla, String columna, String valor, String columnaId) {
        jdbc.update("INSERT INTO " + tabla + " (" + columna + ") VALUES (?)", valor);
        return jdbc.queryForObject(
                "SELECT " + columnaId + " FROM " + tabla + " WHERE " + columna + " = ?",
                Long.class, valor);
    }
}
