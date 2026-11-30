#!/bin/bash
set -euo pipefail

validate_password() {
  local name="$1"
  local value="${2:-}"
  if [[ -z "$value" ]]; then
    echo "ERROR: La variable de entorno ${name} es obligatoria para inicializar Oracle." >&2
    exit 1
  fi
  if [[ "$value" == *'"'* || "$value" == *$'\n'* || "$value" == *$'\r'* ]]; then
    echo "ERROR: La variable ${name} no puede contener comillas dobles ni saltos de linea." >&2
    exit 1
  fi
}

validate_password "USUARIOS_DB_PASSWORD" "${USUARIOS_DB_PASSWORD:-}"
validate_password "VEHICULOS_DB_PASSWORD" "${VEHICULOS_DB_PASSWORD:-}"
validate_password "VIAJES_DB_PASSWORD" "${VIAJES_DB_PASSWORD:-}"

create_schema() {
  local schema_user="$1"
  local schema_pass="$2"
  sqlplus -s / as sysdba <<SQL
WHENEVER SQLERROR EXIT SQL.SQLCODE
ALTER SESSION SET CONTAINER = XEPDB1;
DECLARE
  v_exists NUMBER;
BEGIN
  SELECT COUNT(*) INTO v_exists FROM dba_users WHERE username = UPPER('${schema_user}');
  IF v_exists = 0 THEN
    EXECUTE IMMEDIATE 'CREATE USER ${schema_user} IDENTIFIED BY "${schema_pass}" DEFAULT TABLESPACE USERS TEMPORARY TABLESPACE TEMP QUOTA UNLIMITED ON USERS';
  ELSE
    EXECUTE IMMEDIATE 'ALTER USER ${schema_user} IDENTIFIED BY "${schema_pass}" QUOTA UNLIMITED ON USERS';
  END IF;
END;
/
GRANT CREATE SESSION, CREATE TABLE, CREATE VIEW, CREATE SEQUENCE, CREATE TRIGGER, CREATE PROCEDURE TO ${schema_user};
EXIT;
SQL
}

create_schema "BELMONTE_USUARIOS" "${USUARIOS_DB_PASSWORD}"
create_schema "BELMONTE_VEHICULOS" "${VEHICULOS_DB_PASSWORD}"
create_schema "BELMONTE_VIAJES" "${VIAJES_DB_PASSWORD}"

echo "Esquemas BELMONTE_USUARIOS, BELMONTE_VEHICULOS y BELMONTE_VIAJES inicializados correctamente en XEPDB1."
