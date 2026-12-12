-- Se puede aplicar también sobre el volumen de la práctica del viernes.
BEGIN;
CREATE TABLE IF NOT EXISTS expediente_acta (
    solicitud_id uuid PRIMARY KEY,
    nombre_completo text NOT NULL,
    cedula varchar(10) NOT NULL CHECK (cedula ~ '^[0-9]{10}$'),
    correo text NOT NULL,
    carrera text NOT NULL,
    nota_titulacion numeric NOT NULL CHECK (nota_titulacion BETWEEN 0 AND 10)
);

CREATE TABLE IF NOT EXISTS acta (
    id uuid PRIMARY KEY,
    solicitud_id uuid NOT NULL REFERENCES expediente_acta,
    version integer NOT NULL CHECK (version > 0),
    fecha_generacion timestamptz NOT NULL,
    contenido text NOT NULL,
    UNIQUE (solicitud_id, version)
);

-- Datos ficticios para la demostración local. El tercer voto se registra desde Postman.
INSERT INTO expediente_acta VALUES
    ('4c21d58c-28f1-46c5-a0d5-9147a9f44c71', 'Estudiante de demostración A',
     '0000000001', 'estudiante.a@example.org', 'Ingeniería de Software', 9.2),
    ('9b7e4c2a-1d3f-4a58-8c6b-2e9f0a1b3c4d', 'Estudiante de demostración B',
     '0000000002', 'estudiante.b@example.org', 'Ingeniería de Software', 8.5)
ON CONFLICT DO NOTHING;

INSERT INTO evaluacion (solicitud_id, docente_id, calificacion, observaciones) VALUES
    ('4c21d58c-28f1-46c5-a0d5-9147a9f44c71','5a3c8e11-9d47-4f2b-a6c0-1e8b7d4f2a93',9,'Ejemplo de tribunal A'),
    ('4c21d58c-28f1-46c5-a0d5-9147a9f44c71','c2b9d7e4-6a1f-4e83-9b5d-8f0a3c7e2d61',8.5,'Ejemplo de tribunal B')
ON CONFLICT (solicitud_id, docente_id) DO NOTHING;
COMMIT;
