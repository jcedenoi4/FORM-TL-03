create table if not exists tribunal_asignado (
    solicitud_id uuid not null,
    docente_id uuid not null,
    primary key (solicitud_id, docente_id)
);

create table if not exists evaluacion (
    id uuid primary key default gen_random_uuid(),
    solicitud_id uuid not null,
    docente_id uuid not null,
    calificacion numeric not null check (calificacion between 0 and 10),
    observaciones varchar(1000) not null default '',
    actualizado_en timestamptz not null default clock_timestamp(),
    unique (solicitud_id, docente_id),
    foreign key (solicitud_id, docente_id)
        references tribunal_asignado (solicitud_id, docente_id)
);

create table if not exists correccion_evaluacion (
    id bigint generated always as identity primary key,
    evaluacion_id uuid not null references evaluacion (id),
    corregido_en timestamptz not null,
    calificacion_anterior numeric not null,
    calificacion_nueva numeric not null,
    observaciones_anteriores varchar(1000) not null,
    observaciones_nuevas varchar(1000) not null
);

create or replace function registrar_correccion() returns trigger language plpgsql as $$
begin
    new.actualizado_en := clock_timestamp();
    insert into correccion_evaluacion (
        evaluacion_id, corregido_en, calificacion_anterior, calificacion_nueva,
        observaciones_anteriores, observaciones_nuevas
    ) values (
        old.id, new.actualizado_en, old.calificacion, new.calificacion,
        old.observaciones, new.observaciones
    );
    return new;
end;
$$;

drop trigger if exists guardar_correccion on evaluacion;

create trigger guardar_correccion
before update of calificacion, observaciones on evaluacion
for each row
when ((old.calificacion, old.observaciones) is distinct from
      (new.calificacion, new.observaciones))
execute function registrar_correccion();
