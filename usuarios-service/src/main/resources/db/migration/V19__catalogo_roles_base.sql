INSERT INTO roles (nombre_rol, descripcion)
SELECT 'ADMINISTRADOR', 'Administrador del sistema'
FROM dual
WHERE NOT EXISTS (
    SELECT 1 FROM roles WHERE UPPER(nombre_rol) = 'ADMINISTRADOR'
);

INSERT INTO roles (nombre_rol, descripcion)
SELECT 'SOLICITANTE', 'Solicitante de traslados'
FROM dual
WHERE NOT EXISTS (
    SELECT 1 FROM roles WHERE UPPER(nombre_rol) = 'SOLICITANTE'
);

INSERT INTO roles (nombre_rol, descripcion)
SELECT 'CONDUCTOR', 'Conductor de traslados'
FROM dual
WHERE NOT EXISTS (
    SELECT 1 FROM roles WHERE UPPER(nombre_rol) = 'CONDUCTOR'
);
