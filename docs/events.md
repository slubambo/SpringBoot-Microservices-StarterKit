# Events between services

A service can announce that something has happened, and other services can react to it. The service that announces it does not have to know who listens, and does not wait for them.

The kit has one example. When someone signs up, the user service announces `user-signed-up`, and the template service writes a welcome note for them.

## Turn it on

Add `events` to `COMPOSE_PROFILES` in `.env`, and start the stack again:

```bash
COMPOSE_PROFILES=events
```

This starts Kafka, which carries the events. Sign up a new user, and `GET /template/notes` shows their welcome note a moment later.

## When to use an event

- **Use an event** when other services should react to something, now or later. If they are away, they catch up when they are back.
- **Call the other service** when you need its answer to go on. `UserServiceClient` in the template service shows how.

## Announce something

Look at `Outbox` and `UserSignedUp` in the user service.

1. Make a record with an id and what others need to know. Leave out names, email addresses and other personal details, because events are kept for a while and many can read them.
2. Publish it with Spring's `ApplicationEventPublisher`, in the same transaction as the change.
3. Add a `store` method for it to `Outbox`, and a topic with the name of the event.

`Outbox` stores the event in the database together with the change, and a moment later sends it to Kafka. If Kafka is away, events wait there. [Decision 6](adr/0006-events-are-stored-before-they-are-sent.md) explains why.

## React to something

Look at `WelcomeNotes` in the template service. It takes care of three things that are easy to forget:

- **The same event can arrive twice.** The service remembers the ids of the events it has handled, in the same transaction as its own change.
- **An event can fail.** It is tried again for about a minute. After that it goes to a topic with `-dlt` at the end of its name, and the next event is handled.
- **Nobody is signed in.** An event is not a request, so there is no caller. The service has to say itself on whose behalf it changes something.

To see the events that were set aside:

```bash
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
  --topic user-signed-up-dlt --from-beginning --timeout-ms 5000
```

Services made with `new-service.sh` start with this example too. If you do not need it, delete `WelcomeNotes` and `WelcomeNoteTests`.

## Before you go to production

The Kafka in `docker-compose.yml` is one server without a password, for development. In production, use several servers or a hosted Kafka, and set its address with `KAFKA_SERVERS`. The [Spring Boot documentation](https://docs.spring.io/spring-boot/reference/messaging/kafka.html) explains how to sign in to it.
