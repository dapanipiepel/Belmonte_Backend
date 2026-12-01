package com.belmonte.vehiculos_service;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.belmonte.vehiculos_service.repository.MarcaVehiculoRepository;
import com.belmonte.vehiculos_service.repository.ModeloVehiculoRepository;
import com.belmonte.vehiculos_service.repository.TipoVehiculoRepository;
import com.belmonte.vehiculos_service.repository.VehiculoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
class VehiculosApiTest {
    @Autowired private MockMvc mvc;
    @Autowired private VehiculoRepository vehiculos;
    @Autowired private TipoVehiculoRepository tipos;
    @Autowired private MarcaVehiculoRepository marcas;
    @Autowired private ModeloVehiculoRepository modelos;

    @BeforeEach
    void cleanDb() {
        vehiculos.deleteAll();
        modelos.deleteAll();
        marcas.deleteAll();
        tipos.deleteAll();
    }

    @Test
    void returnsEmptyCatalogsCleanlyWhenDatabaseHasNoSeedData() throws Exception {
        mvc.perform(get("/api/vehiculos/catalogos/tipos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/vehiculos/catalogos/marcas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/vehiculos/catalogos/modelos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void createsVehicleWithNewCatalogNamesAndDeduplicatesNormalizedValues() throws Exception {
        String primerVehiculo = """
                {
                  "tipo": "  Minibús   Ejecutivo ",
                  "marca": "  Toyota ",
                  "modelo": " Hiace  GL ",
                  "patente": " abcd12 ",
                  "anio": 2025,
                  "color": "  Blanco ",
                  "capacidadPasajeros": 12
                }
                """;
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON).content(primerVehiculo))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipo").value("Minibús Ejecutivo"))
                .andExpect(jsonPath("$.marca").value("Toyota"))
                .andExpect(jsonPath("$.modelo").value("Hiace GL"))
                .andExpect(jsonPath("$.patente").value("ABCD12"))
                .andExpect(jsonPath("$.color").value("Blanco"))
                .andExpect(jsonPath("$.activo").value(true));

        Long tipoId = tipos.findAll().get(0).getId();
        Long marcaId = marcas.findAll().get(0).getId();
        Long modeloId = modelos.findAll().get(0).getId();

        String segundoVehiculoMismosCatalogos = """
                {
                  "tipo": "minibús ejecutivo",
                  "marca": "TOYOTA",
                  "modelo": "hiace gl",
                  "patente": "EFGH34",
                  "anio": 2026,
                  "capacidadPasajeros": 14
                }
                """;
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON).content(segundoVehiculoMismosCatalogos))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tipoId").value(tipoId))
                .andExpect(jsonPath("$.marcaId").value(marcaId))
                .andExpect(jsonPath("$.modeloId").value(modeloId));

        assertEquals(1, tipos.count());
        assertEquals(1, marcas.count());
        assertEquals(1, modelos.count());

        String tercerVehiculoNuevoModeloEnMarcaExistente = """
                {
                  "tipoId": %d,
                  "marcaId": %d,
                  "modelo": "Coaster",
                  "patente": "IJKL56",
                  "anio": 2025,
                  "capacidadPasajeros": 24
                }
                """.formatted(tipoId, marcaId);
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON)
                        .content(tercerVehiculoNuevoModeloEnMarcaExistente))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.marcaId").value(marcaId))
                .andExpect(jsonPath("$.modelo").value("Coaster"));

        assertEquals(1, marcas.count());
        assertEquals(2, modelos.count());

        mvc.perform(get("/api/vehiculos/catalogos/tipos"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].descripcion").value("Minibús Ejecutivo"));
        mvc.perform(get("/api/vehiculos/catalogos/marcas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].nombre").value("Toyota"));
        mvc.perform(get("/api/vehiculos/catalogos/modelos").param("marcaId", String.valueOf(marcaId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].nombre").value("Coaster"))
                .andExpect(jsonPath("$[1].nombre").value("Hiace GL"));

        // Catalog endpoints also deduplicate normalized values
        mvc.perform(post("/api/vehiculos/catalogos/marcas").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nombre\":\"  toyota  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(marcaId));

        // Validation when neither IDs nor text are provided
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"patente\":\"MISS01\",\"anio\":2025,\"capacidadPasajeros\":4}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tipo\":\"Van\",\"modelo\":\"Sprinter\",\"patente\":\"MISS02\",\"anio\":2025,\"capacidadPasajeros\":4}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createsCatalogsAndVehiclesAndValidatesRequests() throws Exception {
        mvc.perform(post("/api/vehiculos/catalogos/tipos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"codigo\":\"TEST\",\"descripcion\":\"Tipo test\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/vehiculos/catalogos/marcas").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"Marca test\"}"))
                .andExpect(status().isCreated());
        Long tipoId = tipos.findAll().stream().filter(t -> t.getCodigo().equals("TEST")).findFirst().orElseThrow().getId();
        Long marcaId = marcas.findAll().stream().filter(m -> m.getNombre().equals("Marca test")).findFirst().orElseThrow().getId();
        mvc.perform(post("/api/vehiculos/catalogos/modelos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"marcaId\":%d,\"nombre\":\"Modelo test\"}".formatted(marcaId)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.marcaId").value(marcaId));
        mvc.perform(get("/api/vehiculos/catalogos/tipos"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.codigo == 'TEST')]").exists());
        mvc.perform(get("/api/vehiculos/catalogos/marcas"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.nombre == 'Marca test')]").exists());
        mvc.perform(get("/api/vehiculos/catalogos/modelos"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.nombre == 'Modelo test')]").exists());
        mvc.perform(post("/api/vehiculos/catalogos/modelos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"marcaId\":999999,\"nombre\":\"Modelo invalido\"}"))
                .andExpect(status().isNotFound());
        Long modeloId = modelos.findAll().stream().filter(m -> m.getNombre().equals("Modelo test")).findFirst().orElseThrow().getId();
        String request = """
                {"tipoId":%d,"modeloId":%d,"patente":"ZZZZ-99","anio":2025,
                 "color":"Azul","capacidadPasajeros":4,"activo":false}
                """.formatted(tipoId, modeloId);
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.marca").value("Marca test"))
                .andExpect(jsonPath("$.modeloId").value(modeloId))
                .andExpect(jsonPath("$.activo").value(false));
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tipoId\":%d,\"modeloId\":%d,\"patente\":\"ZZZZ-98\",\"anio\":2025,\"capacidadPasajeros\":4}"
                        .formatted(tipoId, modeloId)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.activo").value(true));
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tipoId\":1,\"modeloId\":1,\"patente\":\"BAD\",\"anio\":2025,\"capacidadPasajeros\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/vehiculos").contentType(MediaType.APPLICATION_JSON)
                .content("{\"tipoId\":999999,\"modeloId\":1,\"patente\":\"NONE\",\"anio\":2025,\"capacidadPasajeros\":4}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/vehiculos").param("soloActivos", "false"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.patente == 'ZZZZ-99')]").exists());
        mvc.perform(get("/api/vehiculos"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.patente == 'ZZZZ-99')]").doesNotExist());
    }
}
