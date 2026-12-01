CREATE UNIQUE INDEX uq_paises_nombre_norm ON paises (UPPER(TRIM(nombre_pais)));
CREATE UNIQUE INDEX uq_regiones_pais_nombre_norm ON regiones (pais_id, UPPER(TRIM(nombre_region)));
CREATE UNIQUE INDEX uq_comunas_region_nombre_norm ON comunas (region_id, UPPER(TRIM(nombre_comuna)));
