# Upgrading from 2.x

Version 3 makes tokens and the naming server safer, lets users sign out, and adds Kubernetes, events and a config server. Your data stays. Everyone has to sign in again once.

## If you only run the kit

```bash
git pull
docker compose up -d --build --wait
```

Your `.env` keeps working. New settings that are missing there have the value from `.env.example`. Before production, set your own `NAMING_SERVER_PASSWORD`, `API_GATEWAY_SECRET` and `TEMPLATE_SERVICE_SECRET`, as [the security guide](security.md#before-you-go-to-production) describes.

## What clients notice

- The token from signing in only works at the gateway. Requests that go straight to the port of a service are refused.
- The naming server's dashboard asks for a password. Sign in as `services` with `NAMING_SERVER_PASSWORD`.

## If you added database migrations to the kit's own services

Do this before you start the new version. Rename the kit's new files to your next free numbers:

- user service: `V2__create_sign_ins.sql` and `V3__create_outbox.sql`
- template service: `V2__create_handled_events.sql`

## If you made your own services

Git merges version 3 without touching your own services, but each of them needs the changes below. The examples are for `orders-service`.

**1. In `docker-compose.yml`**, replace `EUREKA_DEFAULT_ZONE` of your service and add two lines. Without this, your service cannot register.

```yaml
      EUREKA_DEFAULT_ZONE: http://services:${NAMING_SERVER_PASSWORD:-naming-server-dev-only}@naming-server:8761/eureka
      TOKEN_URI: http://user-service:8000/token
      SERVICE_SECRET: ${ORDERS_SERVICE_SECRET:-orders-service-dev-only}
```

Give the user service the same secret, under its own `environment`:

```yaml
      ORDERS_SERVICE_SECRET: ${ORDERS_SERVICE_SECRET:-orders-service-dev-only}
```

**2. In the user service's `application.yml`**, add your service under `app.token.services`, with the services that it calls:

```yaml
      orders-service:
        secret: ${ORDERS_SERVICE_SECRET:orders-service-dev-only}
        may-call: user-service
```

**3. In your service's `application.yml`**, replace `defaultZone` and add the two blocks below it:

```yaml
      defaultZone: ${EUREKA_DEFAULT_ZONE:http://services:${NAMING_SERVER_PASSWORD:naming-server-dev-only}@localhost:8761/eureka}
```

```yaml
app:
  security:
    token-uri: ${TOKEN_URI:http://localhost:8000/token}
    service-secret: ${SERVICE_SECRET:orders-service-dev-only}

logging:
  level:
    # At the info level, this writes the address of the naming server with the password in it
    com.netflix.discovery.shared.transport.decorator.RedirectingEurekaHttpClient: warn
```

**4. If your service calls other services**, move it from OpenFeign to Spring's HTTP service clients. A `@FeignClient` still compiles, but no longer sends the caller's token. The other service then refuses the call, and a fallback can hide that.

- Change each `@FeignClient` the way [`UserServiceClient`](../template-service/src/main/java/com/microservices/templateservice/user/UserServiceClient.java) does it.
- Remove `@EnableFeignClients` from the application class.
- In `pom.xml`, replace `spring-cloud-starter-openfeign` with `spring-boot-starter-restclient`, which has the group `org.springframework.boot`. Remove `feign-micrometer`.
- In `application.yml`, replace the `openfeign` block with the timeouts for the new clients:

  ```yaml
  spring:
    http:
      clients:
        connect-timeout: 1s
        read-timeout: 3s
  ```

- If you kept the example tests, copy `theAuthorIsLookedUpOnBehalfOfTheCaller` from the template service's `NoteApiTests`, with the import of `JWTClaimsSet`.

**5. Only for the optional parts and Kubernetes:** your service also needs the settings for the config server and Kafka, and a file in `k8s`. To see everything that a service has in version 3, run `./scripts/new-service.sh example 8999` in a throwaway copy of your project and look at `git diff` and `git status`.

Then run the tests, start everything, and check that your service works through the gateway:

```bash
./mvnw verify
docker compose up -d --build --wait
SERVICE_PATHS="template orders" ./scripts/smoke-test.sh
```

`SERVICE_PATHS` lists the services that still have the example notes API. Leave yours out if you have replaced it.
