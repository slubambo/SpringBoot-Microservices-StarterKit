# Events are stored before they are sent

When a user signs up, the user service has to do two things: save the account and announce it. If it saved first and then sent the event to Kafka, a crash or a Kafka outage in between would lose the event, and nobody would notice. So it stores the event in its own database, in the same transaction as the account, and sends it from there. This is known as a transactional outbox.

## Considered options

- **Send to Kafka right after saving.** Less code, but events get lost, and in an example that many projects copy, that matters more than thirty lines.
- **Debezium, which reads changes from the database log.** Good at high volume, but a second system to run and understand.
- **Spring Modulith.** Has an outbox built in. A good choice if you also use it to structure your services, but too much to learn for one event.
- **RabbitMQ instead of Kafka.** Would work as well for this example. Kafka keeps events, so a service added later can still read the older ones.

## Consequences

- An event arrives about a second after the change, and it can arrive twice. Services that listen have to ignore the second one.
- With one copy of the user service, events are sent in order. With several, two events about the same user can change places if they happen within the same second.
- Events are optional, like the other parts that need an extra container. Without the `events` profile, nothing is stored or sent.
