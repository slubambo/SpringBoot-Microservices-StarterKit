# Security

## How a request is checked

1. A user signs in at `POST /auth/sign-in` and gets an access token, signed by the user service with its private key.
2. The client sends the token with each request: `Authorization: Bearer <token>`.
3. The gateway checks the signature, issuer and expiry. It gets the public key from `/.well-known/jwks.json` on the user service.
4. The service checks the token again, reads the user id and roles from it, and applies its own rules.
5. When a service calls another service through an `@HttpExchange` interface, the caller's token goes along. It is not sent to addresses outside the kit.

Services get steps 4 and 5 from the `service-common` module.

## Protecting an endpoint

Every endpoint needs a valid token unless its path is listed in `app.security.public-paths`.

```java
@GetMapping("/reports")
@PreAuthorize("hasRole('ADMIN')")
List<Report> reports(Caller caller) { ... }
```

`Caller` is the signed-in user. It has their `id()` and `roles()`, taken from the token.

## The first administrator

Set `ADMIN_USERNAME`, `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env` and start the stack. The account is created if that username does not exist yet. After that, an administrator can promote others with `PUT /user/{id}/roles`.

## Limiting sign-in attempts

Add `rate-limit` to `COMPOSE_PROFILES` in `.env` to slow down password guessing:

```bash
COMPOSE_PROFILES=rate-limit
```

Each client address can then try to sign in or sign up 10 times, and gets one more try every 6 seconds. After that the gateway answers `429`. Change the number with `SIGN_IN_ATTEMPTS_PER_MINUTE`. The count is kept in Valkey, the open-source continuation of Redis, so all copies of the gateway share it.

If Valkey is down, people can still sign in, without the limit.

**Behind a load balancer or proxy**, all requests seem to come from the proxy, so everyone would share one limit. Set `TRUSTED_PROXIES` in `.env` to the number of proxies in front of the gateway, usually `1`, to use the address that your proxy saw. Only do this if clients cannot reach the gateway directly, because they could otherwise claim any address they like.

## The naming server

The gateway sends each request to whichever program is registered under a service's name. So a program can only register, or read the list of services, with the password in `NAMING_SERVER_PASSWORD`. Docker Compose passes it to the gateway and to every service, including those made with `new-service.sh`.

To open the dashboard at <http://localhost:18761>, sign in as `services` with that password. The health check needs no password.

## Before you go to production

**Use a permanent signing key.** Without one, the user service makes a new key at every start: everyone has to sign in again, and you cannot run two copies of it.

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt.pem
chmod 644 secrets/jwt.pem   # the container runs as another user and must be able to read it
echo 'JWT_PRIVATE_KEY_LOCATION=file:/run/secrets/jwt.pem' >> .env
```

**Change the passwords** in `.env`, with a different one for each service, before the database volume is created. This makes one that is safe to use everywhere, including `NAMING_SERVER_PASSWORD`, which cannot contain characters such as `/` and `@`:

```bash
openssl rand -hex 24
```

**Set `CORS_ALLOWED_ORIGINS`** to the address of your web app.

**Turn off the API docs** with `API_DOCS_ENABLED=false`, unless your API is meant to be public.

**Set `EUREKA_SELF_PRESERVATION=true`**, so that a network fault does not make the naming server forget your services.

**Put HTTPS in front of the gateway**, and do not publish the ports of the services behind it. This matters most for the naming server. A program that registers there as `user-service` would receive people's passwords.

**Know the limits.** A token works until it expires, one hour by default, even if the user is suspended in the meantime. Lower `JWT_LIFETIME` if that is too long for you.
