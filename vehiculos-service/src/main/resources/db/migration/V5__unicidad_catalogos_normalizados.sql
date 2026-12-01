CREATE UNIQUE INDEX uq_tipos_vehiculo_codigo_norm ON tipos_vehiculo (UPPER(TRIM(codigo_tipo)));
CREATE UNIQUE INDEX uq_tipos_vehiculo_desc_norm ON tipos_vehiculo (UPPER(TRIM(descripcion)));
CREATE UNIQUE INDEX uq_marcas_vehiculo_nombre_norm ON marcas_vehiculo (UPPER(TRIM(nombre_marca)));
CREATE UNIQUE INDEX uq_modelos_marca_nombre_norm ON modelos_vehiculo (marca_id, UPPER(TRIM(nombre_modelo)));
