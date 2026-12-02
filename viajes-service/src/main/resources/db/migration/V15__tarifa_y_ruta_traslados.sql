ALTER TABLE traslados ADD (
    distancia_km NUMBER(8,2),
    duracion_estimada_minutos NUMBER(10),
    categoria_vehiculo VARCHAR2(30),
    monto_calculado NUMBER(19)
);

ALTER TABLE traslados ADD CONSTRAINT chk_traslados_distancia_km
    CHECK (distancia_km IS NULL OR distancia_km >= 0);

ALTER TABLE traslados ADD CONSTRAINT chk_traslados_duracion_min
    CHECK (duracion_estimada_minutos IS NULL OR duracion_estimada_minutos > 0);

ALTER TABLE traslados ADD CONSTRAINT chk_traslados_monto_calc
    CHECK (monto_calculado IS NULL OR monto_calculado > 0);
