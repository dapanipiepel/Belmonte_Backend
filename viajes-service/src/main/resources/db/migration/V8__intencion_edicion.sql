DECLARE
    v_count NUMBER;
BEGIN
    SELECT COUNT(*)
    INTO v_count
    FROM user_constraints
    WHERE table_name = 'OPERACIONES_TRASLADOS'
      AND constraint_name = 'CHK_OP_TRAS_INTENCION';

    IF v_count > 0 THEN
        EXECUTE IMMEDIATE 'ALTER TABLE operaciones_traslados DROP CONSTRAINT chk_op_tras_intencion';
    END IF;
END;
/

ALTER TABLE operaciones_traslados ADD CONSTRAINT chk_op_tras_intencion CHECK (
    (sesion_original IS NULL AND solicitud_conductor_id IS NULL AND solicitud_vehiculo_id IS NULL)
    OR
    (sesion_original IS NOT NULL AND solicitud_conductor_id IS NOT NULL
        AND solicitud_conductor_id > 0 AND solicitud_vehiculo_id IS NOT NULL AND solicitud_vehiculo_id > 0)
    OR
    (operacion IN ('crear', 'edicion') AND estado_operacion IS NOT NULL AND estado_operacion = 'PENDIENTE'
        AND sesion_original IS NOT NULL AND solicitud_conductor_id IS NULL AND solicitud_vehiculo_id IS NULL)
);
