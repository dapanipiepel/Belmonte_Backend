ALTER TABLE sesiones_usuario ADD (
    renovada_a_sesion_id VARCHAR2(36 CHAR),
    jwt_emitido_en_ms NUMBER(19)
);

ALTER TABLE sesiones_usuario ADD CONSTRAINT fk_sesion_renovada_a
    FOREIGN KEY (renovada_a_sesion_id) REFERENCES sesiones_usuario (sesion_id);
