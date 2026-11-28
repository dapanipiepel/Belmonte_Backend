# Estado y pendientes de Sara

## Completado

- Asignación y reasignación de conductor y vehículo.
- Motivo y trazabilidad de reasignación.
- Historial público protegido de estados y reasignaciones.
- Edición administrativa de ruta y horario.
- Idempotencia obligatoria de edición.
- Consulta de operación de edición con `Cache-Control: no-store`.
- Validación de coordenadas.
- Motivos limitados a 500 caracteres y 500 bytes UTF-8.
- Diferenciación local de errores internos `401`, `403`, `404` y `503`.
- Verificación de solapamientos con separación mínima de 1 minuto.
- Bloqueo de edición fuera de `PENDIENTE` o `ASIGNADO`.
- Bloqueo de inicio posterior mientras el recurso mantenga un traslado `EN_CURSO`.
- Barreras y recuperación de operaciones existentes.
- Prueba HTTP multihilo en H2 para edición idempotente concurrente con la misma clave y cuerpo.
- Prueba HTTP concurrente en H2 con la misma clave de edición y cuerpos distintos.

## Pendiente de integración real

- Validación de comunas contra una instancia real de `usuarios-service`.
- Concurrencia real sobre Oracle 21c.
- Validación conjunta con microservicios desplegados.
- Validación end-to-end desde Android.

## Pendiente de coordinación con Daniel

- Contrato estable de desactivación y cambio de rol de conductores.
- Integridad eventual de referencias externas.
- Confirmación de disponibilidad de conductores en intervalos.
