# Contributing Guide

Thanks for contributing to `SpringBoot-Microservices-StarterKit`.

This project is designed as a practical starter kit, so contributions should optimize for:
- onboarding speed
- clarity of architecture and docs
- reliable local and CI behavior

## What to contribute

Useful contribution areas:
- bug fixes and regression tests
- starter-kit improvements (DX, config, docs, templates)
- security hardening and sane defaults
- CI/CD and release workflow improvements

## Prerequisites

- Java 25
- Docker with Docker Compose (the tests start their own database)
- Git

## Local setup

1. Fork and clone the repository.
2. Create a branch from `main`.
3. Copy environment config:

```bash
cp .env.example .env
```

4. Start the stack, if you want to try your change by hand:

```bash
docker compose up -d --build --wait
```

The README explains how to run a single service from your IDE. The [glossary](GLOSSARY.md) lists the words we use, and [docs/adr](docs/adr) explains the larger decisions. Please read the matching one before proposing to change it.

## Development workflow

1. Keep changes focused and scoped to one concern.
2. Prefer environment-driven configuration over hardcoded values.
3. Add/update tests when behavior changes.
4. Update docs when user-facing behavior changes, and add a line to `CHANGELOG.md`.
5. When you add a setting to a service in `docker-compose.yml`, add it to the matching file in `k8s` too.
6. When you change `template-service`, the gateway routes, `docker-compose.yml` or `k8s`, check that `scripts/new-service.sh` still works. CI does this too.
7. When you add, move or rename files or settings of an optional part, let `scripts/setup.sh` remove them too. It stops with a message when something it expects is no longer there, and CI tries it with and without each part.

## Branch naming

Use descriptive branch names, for example:
- `fix/jwt-validation-edge-case`
- `feat/ci-compose-health-check`
- `docs/improve-onboarding`

## Test and verification

Before opening a PR, run:

```bash
./mvnw verify
```

For Compose-related changes, also run:

```bash
docker compose up -d --build --wait
./scripts/smoke-test.sh
```

To include the optional parts, as CI does:

```bash
export COMPOSE_PROFILES=observability,rate-limit,config-server,events
docker compose up -d --build --wait
./scripts/smoke-test.sh
```

## Pull request expectations

GitHub fills in a form when you open a PR. Please complete it, and also mention anything that people have to change in their settings or database.

## Commit style

Use short imperative messages, for example:
- `Add compose smoke test for CI`
- `Fix user-service JDBC auth setting`
- `Document Docker publish tag workflow`

## Issues and labels

- Use issue templates for bugs and feature requests.
- Maintainers should triage issues using the label guide in `.github/LABELS.md`.
- Apply `good first issue` only to small, low-risk, well-scoped tasks with clear acceptance criteria.

## Security reports

Do not open public issues for sensitive vulnerabilities.
Use private reporting through GitHub Security Advisories (or contact maintainers directly).
