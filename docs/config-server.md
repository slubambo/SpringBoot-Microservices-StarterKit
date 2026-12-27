# Settings in one place

Each service has its settings in its own `application.yml`. That is enough for most projects. When you have many services that share settings, or want to change settings without building new images, you can turn on the config server.

## Turn it on

Add `config-server` to `COMPOSE_PROFILES` in `.env`, and start the stack again:

```bash
COMPOSE_PROFILES=config-server
```

The gateway and the services then read their settings from the [settings](../settings) folder when they start:

| File | Used by |
| --- | --- |
| `settings/application.yml` | The gateway and every service |
| `settings/template-service.yml` | Only the service with that name |

As an example, `settings/application.yml` limits how many items a client can ask for in one page.

## Which setting wins

From strongest to weakest:

1. An environment variable, such as those in `docker-compose.yml`
2. The file for one service in `settings`
3. `settings/application.yml`
4. The `application.yml` inside the service

So a setting that `docker-compose.yml` passes to a service, such as the address of its database, cannot be changed in `settings`.

## Change a setting

Edit the file, then restart the services that use it:

```bash
docker compose restart template-service
```

A service that cannot reach the config server does not start. That is safer than running with settings you meant to replace. Once it runs, it no longer needs the config server.

Do not put passwords in these files if you commit them. Keep those in `.env`.

## Keep the settings in a Git repository

This gives you a history of changes, and reviews before they go live. In `docker-compose.yml`, under `config-server`, remove `volumes` with the line below it, and add the last two lines here to its `environment`:

```yaml
environment:
  CONFIG_SERVER_PASSWORD: ${CONFIG_SERVER_PASSWORD:-config-server-dev-only}
  SPRING_PROFILES_ACTIVE: git
  SPRING_CLOUD_CONFIG_SERVER_GIT_URI: https://github.com/your-name/your-settings
```

The config server gets new commits by itself. The [Spring Cloud Config documentation](https://docs.spring.io/spring-cloud-config/reference/server/environment-repository/git-backend.html) explains how to sign in to a private repository.

## Outside Docker

Start the config server, and then a service with the profile on:

```bash
./mvnw -pl config-server spring-boot:run
./mvnw -pl template-service spring-boot:run -Dspring-boot.run.profiles=config-server
```
