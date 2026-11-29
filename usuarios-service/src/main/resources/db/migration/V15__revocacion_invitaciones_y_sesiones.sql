ALTER TABLE invitaciones ADD revocada NUMBER(1) DEFAULT 0 NOT NULL;
ALTER TABLE invitaciones ADD fecha_revocacion TIMESTAMP WITH TIME ZONE;
ALTER TABLE invitaciones ADD CONSTRAINT chk_inv_revocada CHECK (
    (revocada = 0 AND fecha_revocacion IS NULL)
    OR (revocada = 1 AND fecha_revocacion IS NOT NULL AND usada = 0)
);

ALTER TABLE sesiones_usuario ADD fecha_revocacion TIMESTAMP WITH TIME ZONE;
