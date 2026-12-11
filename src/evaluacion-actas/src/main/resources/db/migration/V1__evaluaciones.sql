-- Los identificadores del expediente y del docente provienen del PFC.
CREATE TABLE tribunal_asignado (
    solicitud_id uuid NOT NULL,
    docente_id uuid NOT NULL,
    PRIMARY KEY (solicitud_id, docente_id)
);

CREATE TABLE evaluacion (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    solicitud_id uuid NOT NULL,
    docente_id uuid NOT NULL,
    calificacion numeric NOT NULL CHECK (calificacion BETWEEN 0 AND 10),
    observaciones varchar(1000) NOT NULL DEFAULT '',
    actualizado_en timestamptz NOT NULL DEFAULT clock_timestamp(),
    UNIQUE (solicitud_id, docente_id),
    FOREIGN KEY (solicitud_id, docente_id)
        REFERENCES tribunal_asignado (solicitud_id, docente_id)
);

CREATE TABLE correccion_evaluacion (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    evaluacion_id uuid NOT NULL REFERENCES evaluacion (id),
    corregido_en timestamptz NOT NULL,
    calificacion_anterior numeric NOT NULL,
    calificacion_nueva numeric NOT NULL,
    observaciones_anteriores varchar(1000) NOT NULL,
    observaciones_nuevas varchar(1000) NOT NULL
);

CREATE FUNCTION registrar_correccion() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    NEW.actualizado_en := clock_timestamp();
    INSERT INTO correccion_evaluacion (
        evaluacion_id, corregido_en, calificacion_anterior, calificacion_nueva,
        observaciones_anteriores, observaciones_nuevas
    ) VALUES (
        OLD.id, NEW.actualizado_en, OLD.calificacion, NEW.calificacion,
        OLD.observaciones, NEW.observaciones
    );
    RETURN NEW;
END;
$$;

CREATE TRIGGER guardar_correccion
BEFORE UPDATE OF calificacion, observaciones ON evaluacion
FOR EACH ROW
WHEN ((OLD.calificacion, OLD.observaciones) IS DISTINCT FROM
      (NEW.calificacion, NEW.observaciones))
EXECUTE FUNCTION registrar_correccion();
