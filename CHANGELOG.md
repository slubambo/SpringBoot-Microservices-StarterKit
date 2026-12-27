# Changelog

## 3.1.0

Your own names in one command, complete accounts, and images that are checked for vulnerabilities. The images of 3.0.0 have serious known vulnerabilities, so please update.

### Upgrading from 3.0

Data and settings stay as they are. After you have merged this version into your project:

1. If you made services of your own, let them use the new version too. For `orders-service`, this changes the version at the top of its `pom.xml`:

   ```bash
   sed -i.bak 's|<version>3.0.0</version>|<version>3.1.0</version>|' orders-service/pom.xml && rm orders-service/pom.xml.bak
   ```

2. Build and start everything again with `docker compose up -d --build --wait`. Settings that are missing in your `.env` have the values from `.env.example`.
3. Before you use this in production, [set your own mail server](docs/security.md#before-you-go-to-production).

### New

- `scripts/setup.sh` turns the kit into your own project: it changes the Java package, the project name and the image names in one go, and leaves out the optional parts that you do not want.
- Users can change their password, and get a link by email when they have forgotten it. A new password ends their other sign-ins. See [Passwords and email addresses](docs/security.md#passwords-and-email-addresses).
- New users get a link to confirm their email address. Set `EMAIL_CONFIRMATION_REQUIRED=true` to let them sign in only after that.
- A test mailbox catches all emails during development, at <http://localhost:18025>. In production, set your own mail server in `.env`. Without that, no email reaches anyone.
- CI fails when an image has a serious known vulnerability that an update would fix, and the published images are checked every week. See [Checking the images](docs/security.md#checking-the-images).
- Each published image comes with a list of its contents and signed proof of where it was built.

### Changed

- The images are now based on Ubuntu 24.04 instead of 26.04, because it has fewer known vulnerabilities, and get the latest security updates when they are built.

## 3.0.0

Safer tokens, signing out, Kubernetes, and optional events and settings in one place. Data from 2.x stays. [Upgrading from 2.x](docs/upgrading-from-2.x.md) has the steps, also for services that you made yourself.

### Breaking changes

- Everyone has to sign in again once.
- Each access token works in one place. The token from signing in works at the gateway, which swaps it for one that only the right service accepts. Requests that go straight to the port of a service are refused.
- The naming server asks for a password, `NAMING_SERVER_PASSWORD`. A service cannot register without it.
- Services call each other with Spring's own HTTP service clients instead of OpenFeign, which no longer gets new features. A `@FeignClient` no longer sends the caller's token.

### New

- Users can sign out, with `POST /auth/sign-out`.
- [Suspending a user or changing their roles](docs/security.md#ending-a-sign-in) takes effect within a minute, instead of when their token expires.
- [Kubernetes](docs/kubernetes.md): `kubectl apply -k .` runs the kit there, with the settings in `.env`.
- Optional: [events between services](docs/events.md) through Kafka, with an example that gives each new user a welcome note. Turn it on with `events` in `COMPOSE_PROFILES`.
- Optional: a [config server](docs/config-server.md) that hands out settings for all services from one folder or Git repository. Turn it on with `config-server` in `COMPOSE_PROFILES`.

### Fixed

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
