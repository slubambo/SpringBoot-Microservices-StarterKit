-- Events that this service has already reacted to
create table handled_events (
    id         uuid        primary key,
    handled_at timestamptz not null default now()
);
