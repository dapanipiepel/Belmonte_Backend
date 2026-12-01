CREATE TABLE metodos_pago (
    id_metodo_pago NUMBER(19) GENERATED ALWAYS AS IDENTITY (START WITH 1 NOCACHE) NOT NULL,
    codigo_metodo  VARCHAR2(30) NOT NULL,
    descripcion    VARCHAR2(255),
    CONSTRAINT pk_metodos_pago PRIMARY KEY (id_metodo_pago),
    CONSTRAINT uq_metodos_pago_codigo UNIQUE (codigo_metodo)
);

CREATE TABLE estados_pago (
    id_estado_pago NUMBER(19) GENERATED ALWAYS AS IDENTITY (START WITH 1 NOCACHE) NOT NULL,
    codigo_estado  VARCHAR2(20) NOT NULL,
    descripcion    VARCHAR2(255),
    CONSTRAINT pk_estados_pago PRIMARY KEY (id_estado_pago),
    CONSTRAINT uq_estados_pago_codigo UNIQUE (codigo_estado)
);

CREATE TABLE pagos (
    id_pago        NUMBER(19) GENERATED ALWAYS AS IDENTITY (START WITH 1 NOCACHE) NOT NULL,
    traslado_id    NUMBER(19) NOT NULL,
    metodo_pago_id NUMBER(19) NOT NULL,
    estado_pago_id NUMBER(19) NOT NULL,
    monto          NUMBER(12,2) NOT NULL,
    numero_boleta  VARCHAR2(50),
    fecha_pago     TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT pk_pagos PRIMARY KEY (id_pago),
    CONSTRAINT uq_pagos_boleta UNIQUE (numero_boleta),
    CONSTRAINT chk_pagos_monto CHECK (monto > 0),
    CONSTRAINT fk_pagos_traslado FOREIGN KEY (traslado_id) REFERENCES traslados (id_traslado),
    CONSTRAINT fk_pagos_metodo FOREIGN KEY (metodo_pago_id) REFERENCES metodos_pago (id_metodo_pago),
    CONSTRAINT fk_pagos_estado FOREIGN KEY (estado_pago_id) REFERENCES estados_pago (id_estado_pago)
);

CREATE TABLE evaluaciones (
    id_evaluacion  NUMBER(19) GENERATED ALWAYS AS IDENTITY (START WITH 1 NOCACHE) NOT NULL,
    traslado_id    NUMBER(19) NOT NULL,
    calificacion   NUMBER(1) NOT NULL,
    comentario     VARCHAR2(255),
    fecha_creacion TIMESTAMP WITH TIME ZONE DEFAULT SYSTIMESTAMP NOT NULL,
    CONSTRAINT pk_evaluaciones PRIMARY KEY (id_evaluacion),
    CONSTRAINT uq_evaluacion_traslado UNIQUE (traslado_id),
    CONSTRAINT chk_eval_puntuacion CHECK (calificacion BETWEEN 1 AND 5),
    CONSTRAINT fk_eval_traslado FOREIGN KEY (traslado_id) REFERENCES traslados (id_traslado)
);

INSERT INTO metodos_pago (codigo_metodo, descripcion) VALUES ('WEBPAY', 'Transbank Webpay Plus');
INSERT INTO estados_pago (codigo_estado, descripcion) VALUES ('APROBADO', 'Pago aprobado por pasarela');
INSERT INTO estados_pago (codigo_estado, descripcion) VALUES ('RECHAZADO', 'Pago rechazado o cancelado');

CREATE INDEX idx_pagos_traslado ON pagos (traslado_id);
CREATE INDEX idx_pagos_metodo ON pagos (metodo_pago_id);
CREATE INDEX idx_pagos_estado ON pagos (estado_pago_id);
