CREATE TABLE dispositivos_fcm (
    id_dispositivo NUMBER(19) GENERATED ALWAYS AS IDENTITY (START WITH 1 NOCACHE) NOT NULL,
    usuario_id NUMBER(19) NOT NULL,
    token VARCHAR2(512) NOT NULL,
    plataforma VARCHAR2(20) NOT NULL,
    activo NUMBER(1) DEFAULT 1 NOT NULL,
    fecha_actualizacion TIMESTAMP NOT NULL,
    CONSTRAINT pk_dispositivos_fcm PRIMARY KEY (id_dispositivo),
    CONSTRAINT uq_dispositivos_fcm_token UNIQUE (token),
    CONSTRAINT fk_dispositivos_fcm_usuario FOREIGN KEY (usuario_id) REFERENCES usuarios (id_usuario),
    CONSTRAINT chk_dispositivos_fcm_activo CHECK (activo IN (0, 1))
);

CREATE INDEX idx_disp_fcm_usr_act ON dispositivos_fcm (usuario_id, activo);
