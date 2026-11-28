# Contratos API de traslados

## Edición administrativa de ruta y horario

- Método: `PATCH`
- Ruta: `/api/traslados/{id}/ruta`
- Rol: `ADMINISTRADOR`
- Encabezados:
  - `Authorization: Bearer <token>`
  - `Idempotency-Key: <clave-1-a-100-caracteres>`
- Estados permitidos: `PENDIENTE` y `ASIGNADO`.
- No se permite editar traslados `EN_CURSO`, `FINALIZADO` o `CANCELADO`.

```json
{
  "origen": {
    "comunaId": 1,
    "direccion": "Aeropuerto Arturo Merino Benitez",
    "latitud": -33.392,
    "longitud": -70.785
  },
  "destino": {
    "comunaId": 2,
    "direccion": "Hotel Central",
    "latitud": -33.437,
    "longitud": -70.650
  },
  "fechaHoraViaje": "2026-12-01T10:00:00-03:00",
  "fechaHoraTerminoEstimado": "2026-12-01T11:00:00-03:00",
  "numeroVuelo": "LA123",
  "motivo": "Cambio de terminal"
}
```

Respuestas:

- `200`: edición aplicada y traslado actualizado.
- `400`: entrada inválida, coordenadas incompletas o motivo demasiado largo.
- `401`: sesión inválida o revocada.
- `403`: el usuario no es administrador.
- `404`: traslado o comuna inexistente.
- `409`: conflicto de estado, horario o idempotencia.
- `503`: dependencia necesaria no disponible; la operación queda pendiente para reintento.

## Consulta de operación de edición

- Método: `GET`
- Ruta: `/api/traslados/operaciones/edicion?clave=...`
- Rol: `ADMINISTRADOR`
- Respuesta sin caché: `Cache-Control: no-store`

Estados posibles:

```json
{"estado":"PENDIENTE","codigo":null,"resultado":null}
```

```json
{
  "estado": "COMPLETADA",
  "codigo": 200,
  "resultado": {}
}
```

```json
{"estado":"NO_DISPONIBLE","codigo":null,"resultado":null}
```

## Historial de trazabilidad

- Método: `GET`
- Ruta: `/api/traslados/{id}/historial`
- Roles: `ADMINISTRADOR`, solicitante creador y conductor asignado.
- Orden: cronológico ascendente.

Ejemplo de respuesta:

```json
[
  {
    "id": 12,
    "tipo": "ESTADO",
    "estado": "PENDIENTE",
    "usuarioId": 7,
    "fechaHora": "2026-12-01T13:00:00Z",
    "motivo": null,
    "conductorAnteriorId": null,
    "conductorNuevoId": null,
    "vehiculoAnteriorId": null,
    "vehiculoNuevoId": null
  },
  {
    "id": 13,
    "tipo": "REASIGNACION",
    "estado": "ASIGNADO",
    "usuarioId": 5,
    "fechaHora": "2026-12-01T13:10:00Z",
    "motivo": "Reasignacion: Cambio por disponibilidad; conductor=20->21; vehiculo=30->31",
    "conductorAnteriorId": 20,
    "conductorNuevoId": 21,
    "vehiculoAnteriorId": 30,
    "vehiculoNuevoId": 31
  }
]
```
