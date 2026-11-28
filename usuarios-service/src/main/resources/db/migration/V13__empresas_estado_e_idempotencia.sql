ALTER TABLE empresas ADD activa NUMBER(1) DEFAULT 1 NOT NULL;
ALTER TABLE empresas ADD CONSTRAINT chk_empresas_activa CHECK (activa IN (0, 1));

CREATE TABLE operaciones_empresa (
    clave VARCHAR2(100 CHAR) PRIMARY KEY,
    actor_id NUMBER(19),
    operacion VARCHAR2(20 CHAR) NOT NULL,
    empresa_id NUMBER(19),
    solicitud_hash VARCHAR2(64 CHAR),
    estado VARCHAR2(20 CHAR) NOT NULL,
    respuesta_codigo NUMBER(3),
    respuesta_json CLOB,
    creado_en TIMESTAMP WITH TIME ZONE NOT NULL,
    expira_en TIMESTAMP WITH TIME ZONE,
    CONSTRAINT chk_op_emp_operacion CHECK (operacion IN ('CREAR', 'EDITAR', 'ESTADO')),
    CONSTRAINT chk_op_emp_estado CHECK (estado IN ('COMPLETADA', 'EXPIRADA'))
);

CREATE INDEX idx_op_emp_expira ON operaciones_empresa (estado, expira_en);
