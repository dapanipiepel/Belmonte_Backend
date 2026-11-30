ALTER TABLE notificaciones_push_outbox DROP CONSTRAINT chk_notif_push_outbox_estado;

ALTER TABLE notificaciones_push_outbox ADD (
    expira_en TIMESTAMP WITH TIME ZONE,
    fallido_en TIMESTAMP WITH TIME ZONE,
    tokens_pendientes_json CLOB
);

UPDATE notificaciones_push_outbox
SET expira_en = creado_en + INTERVAL '24' HOUR
WHERE expira_en IS NULL;

ALTER TABLE notificaciones_push_outbox MODIFY (
    expira_en NOT NULL
);

ALTER TABLE notificaciones_push_outbox ADD CONSTRAINT chk_notif_push_outbox_estado CHECK (
    estado IN ('PENDIENTE', 'PROCESANDO', 'ENVIADA', 'FALLIDA')
);

CREATE INDEX idx_np_outbox_expira
    ON notificaciones_push_outbox (estado, expira_en);
