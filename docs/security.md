# Security

## How a request is checked

1. A user signs in at `POST /auth/sign-in` and gets an access token, signed by the user service with its private key.
2. The client sends the token with each request: `Authorization: Bearer <token>`.
3. The gateway checks the signature, issuer and expiry. It gets the public key from `/.well-known/jwks.json` on the user service.
4. The service checks the token again, reads the user id and roles from it, and applies its own rules.
5. When a service calls another service through Feign, the caller's token goes along.

Services get steps 4 and 5 from the `service-common` module.

## Protecting an endpoint

Every endpoint needs a valid token unless its path is listed in `app.security.public-paths`.

```java
@GetMapping("/reports")
@PreAuthorize("hasRole('ADMIN')")
List<Report> reports(@CurrentUserId Long userId) { ... }
```

## The first administrator

Set `ADMIN_USERNAME`, `ADMIN_EMAIL` and `ADMIN_PASSWORD` in `.env` and start the stack. The account is created if that username does not exist yet. After that, an administrator can promote others with `PUT /user/{id}/roles`.

## Before you go to production

**Use a permanent signing key.** Without one, the user service makes a new key at every start: everyone has to sign in again, and you cannot run two copies of it.

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt.pem
chmod 644 secrets/jwt.pem   # the container runs as another user and must be able to read it
echo 'JWT_PRIVATE_KEY_LOCATION=file:/run/secrets/jwt.pem' >> .env
```

**Change the passwords** in `.env` before the database volume is created.

**Set `CORS_ALLOWED_ORIGINS`** to the address of your web app.

**Put HTTPS in front of the gateway**, and do not publish the ports of the services behind it.

**Know the limits.** A token works until it expires, one hour by default, even if the user is suspended in the meantime. Lower `JWT_LIFETIME` if that is too long for you.
