package com.belmonte.usuarios_service;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(properties = {
        "jwt.secret=test-jwt-secret-not-for-deployment",
        "internal.api.secret=test-internal-api-secret-minimum-32-bytes",
        "spring.datasource.url=jdbc:h2:mem:dispositivos;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class DispositivoHttpTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void registersMovesAndUnregistersTokenOnlyForAuthenticatedOwner() throws Exception {
        String tokenA = crearSesion();
        String tokenB = crearSesion();
        String fcmToken = "fcm-" + java.util.UUID.randomUUID();
        String body = "{\"token\":\"" + fcmToken + "\",\"plataforma\":\"ANDROID\"}";

        mvc.perform(post("/api/dispositivos").contentType("application/json").content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/dispositivos").header("Authorization", "Bearer " + tokenA)
                        .contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.mensaje").value("Dispositivo registrado."));
        mvc.perform(get("/internal/usuarios/1/dispositivos-activos"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/internal/usuarios/1/dispositivos-activos")
                        .header("X-Belmonte-Internal-Secret", "invalid-secret"))
                .andExpect(status().isForbidden());

        Long usuarioA = usuarioId(tokenA);
        Long usuarioB = usuarioId(tokenB);
        String internalPathA = "/internal/usuarios/" + usuarioA + "/dispositivos-activos";
        String internalPathB = "/internal/usuarios/" + usuarioB + "/dispositivos-activos";
        mvc.perform(get(internalPathA).header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value(fcmToken));

        mvc.perform(post("/api/dispositivos").header("Authorization", "Bearer " + tokenB)
                        .contentType("application/json").content(body))
                .andExpect(status().isOk());
        mvc.perform(get(internalPathA).header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get(internalPathB).header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value(fcmToken));

        mvc.perform(delete("/api/dispositivos").header("Authorization", "Bearer " + tokenA)
                        .contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensaje").value("Dispositivo desregistrado."));
        mvc.perform(get(internalPathB).header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0]").value(fcmToken));

        mvc.perform(delete("/api/dispositivos").header("Authorization", "Bearer " + tokenB)
                        .contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")));
        mvc.perform(get(internalPathB).header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void validatesDevicePayload() throws Exception {
        String accessToken = crearSesion();
        mvc.perform(post("/api/dispositivos").header("Authorization", "Bearer " + accessToken)
                        .contentType("application/json")
                        .content("{\"token\":\" \",\"plataforma\":\"ANDROID\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void internalEndpointDeactivatesInvalidFcmTokensOnlyWithValidInternalSecret() throws Exception {
        String tokenA = crearSesion();
        Long usuarioA = usuarioId(tokenA);
        String fcmValido = "fcm-valido-" + java.util.UUID.randomUUID();
        String fcmInvalido = "fcm-invalido-" + java.util.UUID.randomUUID();

        mvc.perform(post("/api/dispositivos").header("Authorization", "Bearer " + tokenA)
                        .contentType("application/json")
                        .content("{\"token\":\"" + fcmValido + "\",\"plataforma\":\"ANDROID\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/dispositivos").header("Authorization", "Bearer " + tokenA)
                        .contentType("application/json")
                        .content("{\"token\":\"" + fcmInvalido + "\",\"plataforma\":\"ANDROID\"}"))
                .andExpect(status().isOk());

        String deactivateBody = "{\"tokens\":[\"" + fcmInvalido + "\"]}";
        mvc.perform(post("/internal/dispositivos/desactivar")
                        .contentType("application/json").content(deactivateBody))
                .andExpect(status().isForbidden());
        mvc.perform(post("/internal/dispositivos/desactivar")
                        .header("X-Belmonte-Internal-Secret", "wrong-secret")
                        .contentType("application/json").content(deactivateBody))
                .andExpect(status().isForbidden());
        mvc.perform(post("/internal/dispositivos/desactivar")
                        .header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes")
                        .contentType("application/json").content(deactivateBody))
                .andExpect(status().isNoContent());

        mvc.perform(get("/internal/usuarios/" + usuarioA + "/dispositivos-activos")
                        .header("X-Belmonte-Internal-Secret", "test-internal-api-secret-minimum-32-bytes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0]").value(fcmValido));
    }

    private String crearSesion() throws Exception {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String email = suffix + "@example.invalid";
        jdbc.update("INSERT INTO paises (nombre_pais) VALUES (?)", "Pais " + suffix);
        jdbc.update("INSERT INTO tipos_documento (codigo_tipo) VALUES (?)", suffix);
        jdbc.update("INSERT INTO roles (nombre_rol) VALUES (?)", "ROL_" + suffix);
        Long pais = jdbc.queryForObject("SELECT id_pais FROM paises WHERE nombre_pais = ?", Long.class, "Pais " + suffix);
        Long tipo = jdbc.queryForObject("SELECT id_tipo_documento FROM tipos_documento WHERE codigo_tipo = ?", Long.class, suffix);
        Long rol = jdbc.queryForObject("SELECT id_rol FROM roles WHERE nombre_rol = ?", Long.class, "ROL_" + suffix);
        jdbc.update("INSERT INTO personas (pais_documento_id, tipo_documento_id, rut_dni, nombre_completo, email, fecha_creacion) "
                + "VALUES (?, ?, ?, 'Dispositivo test', ?, CURRENT_TIMESTAMP)", pais, tipo, suffix, email);
        Long persona = jdbc.queryForObject("SELECT id_persona FROM personas WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO usuarios (persona_id, rol_id, password, activo) VALUES (?, ?, ?, 1)",
                persona, rol, passwordEncoder.encode("device-test-password"));
        String response = mvc.perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"email\":\"" + email + "\",\"password\":\"device-test-password\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response).get("accessToken").asString();
    }

    private Long usuarioId(String accessToken) throws Exception {
        String claims = accessToken.split("\\.")[1];
        byte[] decoded = java.util.Base64.getUrlDecoder().decode(claims);
        return json.readTree(new String(decoded, java.nio.charset.StandardCharsets.UTF_8))
                .get("usuarioId").asLong();
    }
}
