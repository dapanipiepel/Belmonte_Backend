CREATE TABLE notificaciones_push_outbox (
    event_id VARCHAR2(36 CHAR) NOT NULL,
    traslado_id NUMBER(19) NOT NULL,
    usuario_ids_json CLOB NOT NULL,
    estado_traslado VARCHAR2(20 CHAR) NOT NULL,
    titulo VARCHAR2(160 CHAR) NOT NULL,
    cuerpo VARCHAR2(2000 CHAR) NOT NULL,
    estado VARCHAR2(20 CHAR) DEFAULT 'PENDIENTE' NOT NULL,
    intentos NUMBER(10) DEFAULT 0 NOT NULL,
    disponible_en TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    reclamo_hasta TIMESTAMP WITH TIME ZONE,
    reclamo_id VARCHAR2(36 CHAR),
    creado_en TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    enviado_en TIMESTAMP WITH TIME ZONE,
    ultimo_error VARCHAR2(100 CHAR),
    CONSTRAINT pk_notificaciones_push_outbox PRIMARY KEY (event_id),
    CONSTRAINT chk_notif_push_outbox_estado CHECK (
        estado IN ('PENDIENTE', 'PROCESANDO', 'ENVIADA')
    ),
    CONSTRAINT chk_notif_push_outbox_reclamo CHECK (
        (estado = 'PROCESANDO' AND reclamo_hasta IS NOT NULL AND reclamo_id IS NOT NULL)
        OR (estado <> 'PROCESANDO' AND reclamo_hasta IS NULL AND reclamo_id IS NULL)
    )
);

CREATE INDEX idx_np_outbox_due
    ON notificaciones_push_outbox (estado, disponible_en, reclamo_hasta);
