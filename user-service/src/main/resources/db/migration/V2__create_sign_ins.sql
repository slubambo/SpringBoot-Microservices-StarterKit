create table sign_ins (
    id         uuid        primary key,
    user_id    bigint      not null references users (id) on delete cascade,
    expires_at timestamptz not null
);

create index sign_ins_user_id on sign_ins (user_id);
