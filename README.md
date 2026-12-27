# Spring Boot Microservices Starter Kit

[![CI](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/ci.yml/badge.svg)](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/ci.yml)
[![Docker Publish](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/docker-publish.yml/badge.svg)](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/docker-publish.yml)

A working set of Spring Boot microservices to start your own project from. Sign-in, forgotten passwords, a gateway, service discovery, databases, tests and CI are in place, and one command adds a new service.

Built with Java 25, Spring Boot 4.2, Spring Cloud 2026.0 and PostgreSQL 18.

Coming from an older version? Read [Upgrading from 2.x](docs/upgrading-from-2.x.md) or [from 1.x](docs/upgrading-from-1.x.md).

## See it work

In a fresh copy of the kit, add a service for orders and start everything:

```console
$ cp .env.example .env
$ ./scripts/new-service.sh orders 8200
Created orders-service. Its API is at /orders on the gateway.
$ docker compose up -d --build --wait
```

The new service has its own database, and refuses people who are not signed in:

```console
$ curl localhost:18765/orders/notes
{"detail":"Sign in and send a valid token.","status":401,"title":"Unauthorized"}
```

Sign up, sign in, and use it. The answers are shortened here:

```console
$ curl localhost:18765/auth/sign-up -H "Content-Type: application/json" \
    -d '{"name":"Amina","username":"amina","email":"amina@example.com","password":"correct-horse"}'
{"id":1,"name":"Amina","username":"amina","roles":["USER"]}

$ curl localhost:18765/auth/sign-in -H "Content-Type: application/json" \
    -d '{"usernameOrEmail":"amina","password":"correct-horse"}'
{"accessToken":"eyJraWQ...","tokenType":"Bearer","expiresInSeconds":3600}

$ TOKEN=eyJraWQ...
$ curl localhost:18765/orders/notes -H "Authorization: Bearer $TOKEN" \
    -H "Content-Type: application/json" -d '{"title":"First order","body":"Two coffees"}'
{"id":1,"title":"First order","body":"Two coffees","createdBy":1}

$ curl localhost:18765/orders/notes/1 -H "Authorization: Bearer $TOKEN"
{"id":1,"title":"First order","body":"Two coffees","createdBy":1,"authorName":"Amina"}
```

The orders service got `authorName` from the user service. Its API is also on the docs page:

![The API docs page with orders-service selected. It lists the requests to read, create, change and delete notes under /orders/notes.](docs/images/api-docs.png)

## Quick start

You need Docker with Docker Compose. You do not need Java or Maven for this.

```bash
git clone https://github.com/slubambo/SpringBoot-Microservices-StarterKit.git
cd SpringBoot-Microservices-StarterKit
cp .env.example .env
docker compose up -d --build --wait
./scripts/smoke-test.sh
```

The first build downloads everything it needs, so it takes a few minutes. The last command signs up a user and tries the main features.

Then open the API docs at <http://localhost:18765/swagger-ui.html>:

1. Choose **user-service** at the top right, and create an account with `POST /auth/sign-up`.
2. Sign in with `POST /auth/sign-in` and copy the `accessToken`.
3. Paste it under **Authorize**. Choose **template-service** and create a note.

`docker compose down` stops everything. Add `-v` to delete the data too.

## Start your own project

Choose **Use this template** on GitHub, clone your new repository, and give it your own names:

```bash
./scripts/setup.sh com.example.shop shop
```

The first name is your Java package. The second is your project's name, which the Maven build, the images and the containers also get. Then follow the quick start above in your own repository.

You can leave out the parts you do not need, here Kafka and Kubernetes. The others are `config-server`, `observability` and `rate-limit`.

```bash
./scripts/setup.sh com.example.shop shop --without events,kubernetes
```

The script also removes what is only about the kit, such as its changelog. It works once, on a repository without uncommitted changes. From then on the project is yours, so new versions of the kit cannot simply be merged into it.

## Add your own service

```bash
./scripts/new-service.sh orders 8200
```

This creates `orders-service` on port 8200, with its API at `/orders` on the gateway. It is connected to the build, the gateway, the API docs, Docker Compose, Kubernetes and its own database. It starts as a copy of `template-service`, a small notes API with tests, which you then turn into your own feature. The script prints the next steps, and [the template's README](template-service/README.md) shows where to look for what.

## How it compares

| You want | A good choice | What to know |
| --- | --- | --- |
| A working base to build your own services on | This kit | It has no web pages. You bring your own web or mobile app. |
| To generate code from your own data model, with a web app | [JHipster](https://www.jhipster.tech/microservices-architecture/) | Its gateway comes with an Angular, React or Vue app. You need [Node.js](https://github.com/jhipster/generator-jhipster#supported-java-and-node-versions) to run the generator. |
| An example to learn Spring Cloud from | [Spring Petclinic Microservices](https://github.com/spring-petclinic/spring-petclinic-microservices) | It has a web app and a chatbot, but no sign-in: version 4.2.0 does not include Spring Security. By default, its [data is kept in memory](https://github.com/spring-petclinic/spring-petclinic-microservices#database-configuration). |
| One empty application | [Spring Initializr](https://start.spring.io) | You choose the libraries, and connect and set up everything yourself. |

You can check what this kit does yourself:

- **Every service checks who is calling.** Send a request [straight to a service](docs/security.md#each-token-works-in-one-place) with the token from signing in, and it is refused.
- **A new service works at once.** For every change, [CI](.github/workflows/ci.yml) creates one, runs its tests and calls it through the gateway, with Docker Compose and in Kubernetes.
- **You only keep what you need.** CI also [leaves out each optional part](#start-your-own-project) in turn, and builds what is left.
- **The images are checked** for [known vulnerabilities](docs/security.md#checking-the-images), in every change and every week.

## How it fits together

```mermaid
flowchart LR
    client([Client]) --> gateway[api-gateway]
    gateway --> users[user-service]
    gateway --> template[template-service]
    template -->|for the caller| users
    users --> usersdb[(user_service)]
    template --> templatedb[(template_service)]
```

1. A client signs in through the gateway and gets a token, signed by `user-service`.
2. It sends the token with every request. The gateway refuses requests without a valid one, and swaps it for a token that only works at the service the request is for.
3. The service behind the gateway checks that token and applies its own rules.
4. Services find each other through `naming-server`. When one calls another, it swaps the token too, so the next service knows who the caller is.

| Folder | What it is |
| --- | --- |
| `api-gateway` | The single entry point. Routes are in its `application.yml` |
| `naming-server` | Eureka, where services register and find each other |
| `user-service` | Accounts, sign-in and roles |
| `template-service` | The example that new services are copied from |
| `config-server` | Hands out settings from the `settings` folder, if you turn that on |
| `service-common` | Security, auditing, error answers and API docs, shared by every service |
| `service-config` | Reads settings from the config server when you turn that on |
| `service-observability` | Sends traces, metrics and logs when you turn that on |
| `service-test` | Test helpers: a throwaway database and a stand-in for the user service |

## Optional parts

Turn these on with `COMPOSE_PROFILES` in `.env`, separated by commas, and start the stack again.

| Name | What you get |
| --- | --- |
| `observability` | [Traces, metrics and logs](docs/observability.md) in Grafana, at <http://localhost:13000> |
| `rate-limit` | [A limit on repeated sign-in attempts](docs/security.md#limiting-sign-in-attempts), counted in Valkey |
| `events` | [Events between services](docs/events.md) through Kafka, with an example that welcomes new users |
| `config-server` | [Settings for all services in one place](docs/config-server.md), instead of in each service |

## Settings

All settings are in `.env`, and [.env.example](.env.example) explains each one. These ports are used on your machine:

| Port | Used by |
| --- | --- |
| 18765 | Gateway |
| 18761 | Naming server |
| 18000 | User service |
| 18100 | Template service |
| 25432 | PostgreSQL |
| 18025 | Test mailbox, where you can read the emails that the kit sends |
| 11025 | The same mailbox, for a user service that runs outside Docker |

If a port is taken, change it in `.env`.

## Working on the code

You need Java 25 and Docker. The Maven wrapper downloads Maven for you.

```bash
./mvnw verify
```

This builds everything and runs the tests, which start their own databases in Docker.

To run the services outside Docker, start the database and the test mailbox, and then each service in its own terminal:

```bash
docker compose up -d --wait postgres mail
./mvnw -DskipTests install   # once, and after changing a shared module
./mvnw -pl naming-server spring-boot:run
./mvnw -pl user-service spring-boot:run
./mvnw -pl template-service spring-boot:run
./mvnw -pl api-gateway spring-boot:run
```

The gateway is then at <http://localhost:8765>. In an IDE, run the `...Application` classes instead. They need no extra settings.

To change the database, add a file to the service's `src/main/resources/db/migration`, named with the next free number, such as `V5__add_due_date.sql`. Flyway applies it at the next start.

## Kubernetes

The kit also runs in Kubernetes, with the same `.env` file: `kubectl apply -k .` starts it. [The guide](docs/kubernetes.md) has the steps, from creating a local cluster to trying it out.

## Before production

Go through [the security checklist](docs/security.md#before-you-go-to-production). The most important step is to set a permanent signing key.

## Publishing images

Pushing a version tag, such as `v3.1.0`, builds the images for amd64 and arm64 and pushes them to Docker Hub, tagged with the version and `latest`. It then starts the published images and tries them out. [Each image comes with a list of its contents and proof of where it was built](docs/security.md#checking-the-images). This needs two repository secrets: `DOCKERHUB_USERNAME` and `DOCKERHUB_TOKEN`.

To publish from your own machine:

```bash
docker login
DOCKERHUB_USERNAME=your-name IMAGE_TAG=latest ./scripts/build-and-push-images.sh
```

## Older versions

Every [released version](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/releases) stays available, with its images on Docker Hub. To use 2.0.0, for example:

1. Get its files with `git checkout v2.0.0`.
2. Set `IMAGE_TAG=v2.0.0` in `.env`. With `latest`, Docker can download images of the newest version, which do not fit the older files.

## More

- [Security](docs/security.md): how requests are checked, how passwords and emails work, and how to protect an endpoint
- [Traces, metrics and logs](docs/observability.md)
- [Kubernetes](docs/kubernetes.md)
- [Events between services](docs/events.md), with Kafka
- [Settings in one place](docs/config-server.md), with the config server
- [Glossary](GLOSSARY.md): the words this project uses
- [Decisions](docs/adr): why the larger choices were made, and what else was considered
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)

## License

MIT. See [LICENSE](LICENSE).
