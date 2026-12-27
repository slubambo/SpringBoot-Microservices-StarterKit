-- Whether the user has shown that they can read the emails sent to their address
alter table users add column email_confirmed boolean not null default false;

-- Links sent by email. A user has at most one of each kind, so a new one replaces the last.
create table email_links (
    user_id    bigint      not null references users (id) on delete cascade,
    purpose    varchar(30) not null,
    token_hash varchar(64) not null unique,
    sent_at    timestamptz not null,
    expires_at timestamptz not null,
    primary key (user_id, purpose)
);
