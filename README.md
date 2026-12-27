# Spring Boot Microservices Starter Kit

[![CI](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/ci.yml/badge.svg)](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/ci.yml)
[![Docker Publish](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/docker-publish.yml/badge.svg)](https://github.com/slubambo/SpringBoot-Microservices-StarterKit/actions/workflows/docker-publish.yml)

A practical starter kit for building Spring Boot microservices with service discovery, gateway routing, JWT authentication, and inter-service communication.

This project is designed for two outcomes:
- Faster onboarding for developers starting with Spring Boot microservices.
- A production-leaning base template you can fork, extend, containerize, and deploy.

## Stack

- Java 25
- Spring Boot 4.2.1
- Spring Cloud 2026.0.1
- Eureka (service discovery)
- Spring Cloud Gateway
- Spring Security with signed JWTs
- OpenFeign (service-to-service calls)
- PostgreSQL 18 with Flyway migrations
- Docker + Docker Compose

## Services in this repo

- `naming-server`: Eureka, where services register and find each other
- `api-gateway`: the single entry point, which routes requests and refuses invalid tokens
- `user-service`: accounts, sign-in and roles
- `template-service`: the starting point for your own service
- `service-common`: security and auditing that every service shares
- `service-observability`: sends traces, metrics and logs when you turn that on
- `service-test`: test helpers, such as a throwaway database and a stand-in for the user service

## Architecture (request flow)

1. A client signs in through the gateway (`POST /auth/sign-in`) and gets a token signed by `user-service`.
2. It sends the token with every request. The gateway refuses requests without a valid one.
3. The service behind the gateway checks the token again, and applies its own role checks.
4. Services find each other through `naming-server`, and pass the caller's token along when they call each other.

See `docs/security.md` for the details and for what to change before production.

## Create your own service

```bash
./scripts/new-service.sh orders 8200
```

This copies `template-service` to `orders-service` and connects it to the build, the gateway, the API docs, Docker Compose and the database. It has a working example API with sign-in, roles, auditing, paging and tests, ready for you to change.

## API docs

Open `http://localhost:18765/swagger-ui.html` and pick a service at the top right. To call secured endpoints, sign in with `POST /auth/sign-in`, copy the `accessToken`, and paste it under **Authorize**. Set `API_DOCS_ENABLED=false` in production.

## Optional parts

Turn these on with `COMPOSE_PROFILES` in `.env`, separated by commas:

- `observability`: traces, metrics and logs in Grafana, at `http://localhost:13000`. See `docs/observability.md`.
- `rate-limit`: limits repeated sign-in attempts, using Valkey. See `docs/security.md`.

## CI and Automation

- `CI` workflow runs on every pull request, on pushes to `main`, and manual dispatch.
- CI builds and tests every service, then starts the full stack and runs `scripts/smoke-test.sh` against it.
- `Docker Publish` workflow runs only on version tags (`v*`) or manual dispatch.
- Merging to `main` does not push images to Docker Hub by default.

Required GitHub repository secrets for image publishing:
- `DOCKERHUB_USERNAME`
- `DOCKERHUB_TOKEN`

## Quick Start (Docker Compose)

### 1. Configure environment

```bash
cp .env.example .env
```

Edit `.env` if needed (ports, database passwords, Docker Hub username).

Default host ports use a predictable, lower-conflict scheme:
- PostgreSQL: `25432`
- Naming server: `18761`
- API Gateway: `18765`
- User service: `18000`
- Template service: `18100`

Internal container ports remain standard (`5432`, `8761`, `8765`, `8000`, `8100`) for service-to-service communication.

If any of these are still taken on your machine, override values in `.env` (or inline):

```bash
API_GATEWAY_PORT=19765 docker compose up -d
```

### 2. Build and run everything

```bash
docker compose up -d --build --wait
./scripts/smoke-test.sh
```

The images are built from source inside Docker, so you do not need Java or Maven. Leave out `--build` to use the published Docker Hub images.

### 3. Check running services

```bash
docker compose ps
```

- Naming server: `http://localhost:18761`
- API Gateway: `http://localhost:18765`
- User service: `http://localhost:18000`
- Template service: `http://localhost:18100`

### 4. Stop services

```bash
docker compose down
```

To remove DB volume too:

```bash
docker compose down -v
```

## Local Run (without Docker)

This needs Java 25. The Maven wrapper downloads Maven for you.

```bash
docker compose up -d --wait postgres
./mvnw -DskipTests install   # once, and after changing a shared module
./mvnw -pl naming-server spring-boot:run
./mvnw -pl user-service spring-boot:run
./mvnw -pl template-service spring-boot:run
./mvnw -pl api-gateway spring-boot:run
```

Run each service in its own terminal. They connect to the PostgreSQL container by default.

## Default environment variables

See `.env.example` for the full list.

Key values:
- `POSTGRES_PORT=25432`
- `SERVICE_DB_PASSWORD=...`
- `ADMIN_USERNAME`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`: create the first administrator
- `DOCKERHUB_USERNAME=slubambo`

## Docker image publishing (multi-arch)

### Option A: GitHub Actions publish

- On release tag push (for example `v1.0.0`), GitHub Actions builds and publishes multi-arch images.
- You can also trigger publish manually from the `Docker Publish` workflow and provide a custom tag.

### Option B: Local manual publish

This repo includes `scripts/build-and-push-images.sh`, which builds and pushes all 4 service images.

1. Login to Docker Hub

```bash
docker login
```

2. Build and push

```bash
DOCKERHUB_USERNAME=slubambo IMAGE_TAG=latest ./scripts/build-and-push-images.sh
```

It pushes:
- `slubambo/springboot-ms-naming-server:latest`
- `slubambo/springboot-ms-user-service:latest`
- `slubambo/springboot-ms-template-service:latest`
- `slubambo/springboot-ms-api-gateway:latest`

## Notes

- Each service has its own database and login. Its schema lives in `src/main/resources/db/migration`, and Flyway applies new files at startup.
- Before a real deployment, go through the list in `docs/security.md`.

## Contributing

- Read `CONTRIBUTING.md` before opening issues or pull requests.
- Use the built-in GitHub issue templates for bugs and feature requests.
- Maintainers should apply labels using `.github/LABELS.md`.

## Repository Layout

```text
.
├── api-gateway/
├── naming-server/
├── template-service/
├── user-service/
├── docker-compose.yml
├── .env.example
└── scripts/build-and-push-images.sh
```

## License

Licensed under the MIT License.
