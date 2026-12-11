-- Ejecutar con psql -v ON_ERROR_STOP=1 después de aplicar V1.
BEGIN;
DO $$
DECLARE
    expediente uuid := gen_random_uuid();
    docente uuid := gen_random_uuid();
    evaluacion_id_prueba uuid;
BEGIN
    INSERT INTO tribunal_asignado VALUES (expediente, docente);
    BEGIN
        INSERT INTO evaluacion (solicitud_id, docente_id, calificacion)
        VALUES (expediente, gen_random_uuid(), 8);
        RAISE EXCEPTION 'Se aceptó a un docente ajeno al tribunal';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    BEGIN
        INSERT INTO evaluacion (solicitud_id, docente_id, calificacion)
        VALUES (expediente, docente, 10.01);
        RAISE EXCEPTION 'Se aceptó una nota fuera de rango';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    INSERT INTO evaluacion (solicitud_id, docente_id, calificacion)
    VALUES (expediente, docente, 8.75) RETURNING id INTO evaluacion_id_prueba;
    BEGIN
        INSERT INTO evaluacion (solicitud_id, docente_id, calificacion)
        VALUES (expediente, docente, 9);
        RAISE EXCEPTION 'Se aceptó una evaluación duplicada';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    UPDATE evaluacion SET calificacion = 9, observaciones = 'Revisión del anexo'
    WHERE id = evaluacion_id_prueba;
    UPDATE evaluacion SET calificacion = 9 WHERE id = evaluacion_id_prueba;
    IF (SELECT count(*) FROM correccion_evaluacion
        WHERE evaluacion_id = evaluacion_id_prueba) <> 1 OR NOT EXISTS (
        SELECT 1 FROM correccion_evaluacion c JOIN evaluacion e ON e.id = c.evaluacion_id
        WHERE e.id = evaluacion_id_prueba AND c.calificacion_anterior = 8.75
          AND c.calificacion_nueva = 9 AND c.observaciones_anteriores = ''
          AND c.observaciones_nuevas = e.observaciones AND c.corregido_en = e.actualizado_en
    ) THEN
        RAISE EXCEPTION 'La bitácora no coincide con la corrección';
    END IF;
END;
$$;
ROLLBACK;
