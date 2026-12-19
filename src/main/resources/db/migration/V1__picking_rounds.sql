-- A picking round: one generated order picked into one to four roll containers.
-- No picker identity is stored. Orders are synthetic, so every round is flagged as simulated.
create table round (
    id              bigint generated always as identity primary key,
    order_id        text        not null,
    seed            bigint      not null,
    container_count int         not null check (container_count between 1 and 4),
    status          text        not null check (status in ('IN_PROGRESS', 'COMPLETED')),
    is_simulated    boolean     not null default true,
    started_at      timestamptz not null,
    finished_at     timestamptz,
    check ((status = 'COMPLETED') = (finished_at is not null))
);

create index round_started_at_idx on round (started_at desc);

-- Containers are numbered from 1, as on the warehouse floor.
create table round_container (
    round_id     bigint      not null references round (id),
    number       int         not null check (number >= 1),
    closed_at    timestamptz,
    close_reason text check (close_reason in ('MARKED_FULL', 'ROUND_COMPLETED')),
    primary key (round_id, number),
    check ((closed_at is null) = (close_reason is null))
);

-- One row per physical unit. Size and weight are copied from the catalogue, so a
-- stored plan stays readable when the catalogue changes.
create table round_unit (
    id           bigint generated always as identity primary key,
    round_id     bigint  not null references round (id),
    sku          text    not null,
    name         text    not null,
    width_mm     int     not null check (width_mm > 0),
    depth_mm     int     not null check (depth_mm > 0),
    height_mm    int     not null check (height_mm > 0),
    weight_grams int     not null check (weight_grams > 0),
    fragile      boolean not null
);

create index round_unit_round_idx on round_unit (round_id);

-- Every plan the round has had. A new version is added when a container is marked
-- full. Versions are never changed, so a manager can see what the picker was shown.
create table plan_version (
    id               bigint generated always as identity primary key,
    round_id         bigint      not null references round (id),
    version          int         not null check (version >= 1),
    reason           text        not null check (reason in ('INITIAL', 'CONTAINER_MARKED_FULL')),
    closed_container int,
    created_at       timestamptz not null,
    unique (round_id, version),
    check ((reason = 'CONTAINER_MARKED_FULL') = (closed_container is not null))
);

-- Where each unit goes in a version. A unit without a container did not fit anywhere.
-- Positions are in millimetres from the container's back-left floor corner.
create table planned_unit (
    plan_version_id bigint not null references plan_version (id),
    unit_id         bigint not null references round_unit (id),
    step            int check (step >= 1),
    container       int check (container >= 1),
    x_mm            int check (x_mm >= 0),
    y_mm            int check (y_mm >= 0),
    z_mm            int check (z_mm >= 0),
    turned          boolean,
    primary key (plan_version_id, unit_id),
    unique (plan_version_id, step),
    check (num_nulls(step, container, x_mm, y_mm, z_mm, turned) in (0, 6))
);

-- A unit the picker put in a container. A unit is picked once.
create table pick (
    unit_id         bigint primary key references round_unit (id),
    round_id        bigint      not null references round (id),
    plan_version_id bigint      not null references plan_version (id),
    container       int         not null check (container >= 1),
    picked_at       timestamptz not null
);

create index pick_round_idx on pick (round_id);

-- Plans and picks are history: reject any change to them.
create function reject_change() returns trigger
    language plpgsql as
$$
begin
    raise exception '% rows are append-only', tg_table_name using errcode = 'restrict_violation';
end;
$$;

create trigger plan_version_append_only before update or delete on plan_version
    for each row execute function reject_change();
create trigger planned_unit_append_only before update or delete on planned_unit
    for each row execute function reject_change();
create trigger pick_append_only before update or delete on pick
    for each row execute function reject_change();
