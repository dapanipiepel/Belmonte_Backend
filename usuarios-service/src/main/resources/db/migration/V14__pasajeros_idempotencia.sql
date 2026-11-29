CREATE TABLE operaciones_pasajero (
    clave VARCHAR2(100 CHAR) PRIMARY KEY,
    actor_id NUMBER(19),
    operacion VARCHAR2(20 CHAR) NOT NULL,
    solicitud_hash VARCHAR2(64 CHAR),
    estado VARCHAR2(20 CHAR) NOT NULL,
    respuesta_codigo NUMBER(3),
    respuesta_json CLOB,
    creado_en TIMESTAMP WITH TIME ZONE NOT NULL,
    expira_en TIMESTAMP WITH TIME ZONE,
    CONSTRAINT chk_op_pas_operacion CHECK (operacion IN ('CREAR')),
    CONSTRAINT chk_op_pas_estado CHECK (estado IN ('COMPLETADA', 'EXPIRADA'))
);

CREATE INDEX idx_op_pas_expira ON operaciones_pasajero (estado, expira_en);
