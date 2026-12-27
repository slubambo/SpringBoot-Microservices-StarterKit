# Changelog

## Unreleased

**If you added your own database migrations to the user service or the template service**, first rename the new ones from this version to your next free numbers: `V2__create_sign_ins.sql` and `V3__create_outbox.sql` in the user service, `V2__create_handled_events.sql` in the template service.

### New

- The naming server asks for a password, `NAMING_SERVER_PASSWORD`. **If you made your own services with 2.0.0**, copy the new `EUREKA_DEFAULT_ZONE` line from `template-service` in `docker-compose.yml` to each of them, and the new `defaultZone` line in its `application.yml`. Without it they cannot register.
- Users can sign out, with `POST /auth/sign-out`. [Suspending a user or changing their roles](docs/security.md#ending-a-sign-in) now takes effect within a minute, instead of when their token expires. Everyone has to sign in again once after the update.
- [Kubernetes](docs/kubernetes.md): `kubectl apply -k .` runs the kit there, with the settings in `.env`.
- Optional: [events between services](docs/events.md) through Kafka, with an example that gives each new user a welcome note. Turn it on with `events` in `COMPOSE_PROFILES`.
- Optional: a [config server](docs/config-server.md) that hands out settings for all services from one folder or Git repository. Turn it on with `config-server` in `COMPOSE_PROFILES`. **If you made your own services with 2.0.0**, first copy the two `CONFIG_SERVER_` lines and the `config-server` entry under `depends_on` from `template-service` in `docker-compose.yml` to each of them.

### Changed

- Each access token works in one place. The token from signing in works at the gateway, which swaps it for one that only the right service accepts. Requests that go straight to the port of a service, around the gateway, are therefore refused. **If you made your own services with 2.0.0**, [add them to the token exchange](docs/security.md#each-token-works-in-one-place): each needs an entry in `app.token.services` of the user service, and the settings `TOKEN_URI` and `SERVICE_SECRET` as `template-service` has them.
- Services call each other with Spring's own HTTP service clients instead of OpenFeign, which no longer gets new features. Services that you made with 2.0.0 and that use a `@FeignClient` need to change it: `UserServiceClient` in `template-service` shows how, together with the `spring.http.clients` timeouts in its `application.yml`.
- Nothing that identifies the caller is sent to addresses outside the kit.

## 2.0.0

Runs on Spring Boot 4.2, Spring Cloud 2026.0 and Java 25. This version is not compatible with 1.x. See [Upgrading from 1.x](docs/upgrading-from-1.x.md).

### Breaking changes

- PostgreSQL replaces MySQL, with one database and login for each service. Data from 1.x is not moved.
- Every service checks the signed access token itself. The `session-user` header is gone.
- Tokens are signed with a private key instead of `JWT_SECRET`, and expire after one hour by default. Everyone has to sign in again.
- The endpoints for user details and the example API have changed.
- Errors use the Problem Details format.
- Several settings in `.env` have new names.
- Java 25 is needed to build outside Docker.

### New

- `scripts/new-service.sh` creates a service and connects it to everything.
- A complete example API with validation, paging, auditing, ownership and roles.
- API docs for all services on one page.
- Roles, and a first administrator created from settings.
- Database changes with Flyway.
- Optional traces, metrics and logs in Grafana.
- Optional limit on repeated sign-in attempts.
- Tests over HTTP against a real database, and a smoke test of the running stack.
- One Maven build for all services, with a wrapper.
- Containers that run without root rights and report their health.

### Fixed

- New users could not sign in, because their account was never activated.
- Requests with a missing or broken token were answered with a server error.
