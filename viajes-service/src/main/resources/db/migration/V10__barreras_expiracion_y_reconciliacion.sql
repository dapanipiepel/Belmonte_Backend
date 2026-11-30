ALTER TABLE barreras_recurso ADD (
    creado_en TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    expira_en TIMESTAMP WITH TIME ZONE
);

UPDATE barreras_recurso
SET expira_en = creado_en + INTERVAL '5' MINUTE
WHERE estado = 'ABIERTA' AND expira_en IS NULL;

CREATE INDEX idx_barrera_estado_expira ON barreras_recurso (estado, expira_en);
CREATE INDEX idx_op_tras_estado_creado ON operaciones_traslados (estado_operacion, creado_en);
