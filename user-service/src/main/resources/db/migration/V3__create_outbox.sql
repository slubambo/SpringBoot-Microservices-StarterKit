-- Events that still have to be sent to Kafka
create table outbox (
    id          uuid         primary key,
    position    bigint       generated always as identity,
    topic       varchar(200) not null,
    message_key varchar(200) not null,
    payload     text         not null
);

create index outbox_position on outbox (position);
