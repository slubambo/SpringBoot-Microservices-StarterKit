# Security

## How a request is checked

1. A user signs in at `POST /auth/sign-in` and gets an access token, signed by the user service with its private key.
2. The client sends the token with each request: `Authorization: Bearer <token>`.
3. The gateway checks the signature, issuer, expiry and that the token is meant for the gateway. It gets the public key from `/.well-known/jwks.json` on the user service.
4. The gateway swaps the token for one that only works at the service the request goes to.
5. The service checks that token in the same way, reads the user id and roles from it, and applies its own rules.
6. When the service calls another service through an `@HttpExchange` interface, it first swaps the token for one that works there. Nothing is sent to addresses outside the kit.

Services get steps 5 and 6 from the `service-common` module.

## Each token works in one place

A token names the service it is meant for, and every other service refuses it. So a token that leaks from one service, for example through a log file, is of no use anywhere else.

The gateway and the services swap tokens at `POST /token` on the user service, which clients cannot reach. The user service checks three things:

- the secret of the service that asks, such as `TEMPLATE_SERVICE_SECRET` in `.env`
- that the token it wants to swap was meant for that service
- that the service may call the other one, according to `app.token.services` in the user service's `application.yml`

**To let a service call another one**, add the other service's name to its `may-call` list there:

```yaml
app:
  token:
    services:
      orders-service:
        secret: ${ORDERS_SERVICE_SECRET:orders-service-dev-only}
        may-call: user-service, template-service
```

The gateway keeps a swapped token for a minute, so most requests do not wait for the user service.

Because the token from signing in only works at the gateway, send your requests to the gateway during development too, not to the port of a service. [Decision 4](adr/0004-each-token-works-at-one-service.md) explains why it works this way.

## Ending a sign-in

A user signs out with `POST /auth/sign-out`. That ends one sign-in, so they stay signed in on their other devices.

An administrator can suspend a user with `PUT /user/{id}/status`, which ends all of their sign-ins, and change what someone may do with `PUT /user/{id}/roles`.

The gateway checks every minute whether someone is still signed in, and with which roles. So these changes take effect within a minute. Signing out works at once at the copy of the gateway that handled it. To check more or less often, change `app.security.check-sign-in-every` in the gateway's `application.yml`.

If the user service is away, people who used a service in the last 15 minutes can go on using it until their last token for that service expires, which is at most 15 minutes. That includes someone who was suspended just before the user service went away. [Decision 5](adr/0005-the-gateway-checks-sign-ins.md) explains why it works this way.

## Passwords and email addresses

These requests go to the gateway, like all others:

| Request | Body | What it does |
| --- | --- | --- |
| `POST /auth/change-password` | `currentPassword`, `newPassword` | Changes the password of the signed-in user, and ends their other sign-ins |
| `POST /auth/forgot-password` | `email` | Sends a link to choose a new password |
| `POST /auth/reset-password` | `token`, `newPassword` | Sets a new password with the token from that link, and ends all of the user's sign-ins |
| `POST /auth/confirm-email` | `token` | Confirms an email address with the token from the link that a new user gets |
| `POST /auth/resend-confirmation` | `email` | Sends that link again |

A link works once. It expires after an hour for a password, and after a day for an address. A user gets at most one email of each kind per minute. If the mail server is away, the email is not sent later, but the user can ask for another one.

Asking for a link gives the same answer whether or not there is an account with that address. Signing up does not hide this: it refuses an address that is already taken.

**Your web app needs two pages**, because the kit has none itself. The links lead to `/reset-password` and `/confirm-email` at `WEB_APP_URL`, with the token at the end: `https://shop.example/reset-password#token=...`. Read it with `location.hash` and send it in the request above. The part after `#` is not sent to web servers, so the token does not end up in their logs. On the page for confirming an address, wait until the user presses a button. Some mail programs open links by themselves to check them, and that would use the link up.

**During development**, a test mailbox catches every email. Open <http://localhost:18025> to read them.

**To let people sign in only after they have confirmed their address**, set `EMAIL_CONFIRMATION_REQUIRED=true` in `.env`. This also applies to accounts that existed before, so give people a way to ask for the link again. The first administrator does not need to confirm.

To change the texts of the emails, edit `AccountEmails` in the user service.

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

Each client address can then try to sign in 10 times, and gets one more try every 6 seconds. Signing up and the requests about [passwords and email addresses](#passwords-and-email-addresses) count too. After that the gateway answers `429`. Change the number with `SIGN_IN_ATTEMPTS_PER_MINUTE`. The count is kept in Valkey, the open-source continuation of Redis, so all copies of the gateway share it.

If Valkey is down, people can still sign in, without the limit.

**Behind a load balancer or proxy**, all requests seem to come from the proxy, so everyone would share one limit. Set `TRUSTED_PROXIES` in `.env` to the number of proxies in front of the gateway, usually `1`, to use the address that your proxy saw. Only do this if clients cannot reach the gateway directly, because they could otherwise claim any address they like.

## The naming server

The gateway sends each request to whichever program is registered under a service's name. So a program can only register, or read the list of services, with the password in `NAMING_SERVER_PASSWORD`. Docker Compose passes it to the gateway and to every service, including those made with `new-service.sh`.

To open the dashboard at <http://localhost:18761>, sign in as `services` with that password. The health check needs no password.

## Checking the images

CI looks for known vulnerabilities in every image, also in Java and the operating system. It fails when there is a serious one, rated high or critical, that an update would fix. The images on Docker Hub are checked every Monday, because new vulnerabilities are found all the time.

To check the images yourself:

```bash
docker compose --profile '*' build --pull --no-cache
./scripts/scan-images.sh
```

**When it finds something**, the `TYPE` column shows where the problem is:

- `deb` is the operating system. Building again, as above, installs its latest updates.
- `java-archive` is a library. Update it in `pom.xml`, or merge the pull request that Dependabot made for it. If another library brings it in, set a newer version under `dependencyManagement` there, as is done for `guava`.
- If there is no way to update yet, and you know that it does not affect you, accept it for now in `.grype.yaml`, with the reason.

Then publish a new version, so that the images on Docker Hub get the update too.

**To see what is in a published image**, such as the version of each library. This works for images published after 3.0.0:

```bash
docker buildx imagetools inspect slubambo/springboot-ms-user-service:latest \
  --format '{{ range (index .SBOM "linux/amd64").SPDX.packages }}{{ println .name .versionInfo }}{{ end }}'
```

**To check that a published image was built by this repository**, and not by somebody else, use the [GitHub CLI](https://cli.github.com):

```bash
gh attestation verify oci://docker.io/slubambo/springboot-ms-user-service:latest \
  --repo slubambo/SpringBoot-Microservices-StarterKit
```

GitHub only signs this for public repositories, and for private ones with GitHub Enterprise Cloud.

## Before you go to production

**Use a permanent signing key.** Without one, the user service makes a new key at every start: everyone has to sign in again, and you cannot run two copies of it.

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out secrets/jwt.pem
chmod 644 secrets/jwt.pem   # the container runs as another user and must be able to read it
echo 'JWT_PRIVATE_KEY_LOCATION=file:/run/secrets/jwt.pem' >> .env
```

**Change the passwords and secrets** in `.env`, with a different one for each service, before the database volume is created. This makes one that is safe to use everywhere, including the secrets of the services and `NAMING_SERVER_PASSWORD`, which cannot contain characters such as `/` and `@`:

```bash
openssl rand -hex 24
```

**Set `CORS_ALLOWED_ORIGINS` and `WEB_APP_URL`** to the address of your web app.

**Set your own mail server** with the `MAIL_` settings in `.env`, and `MAIL_TLS_REQUIRED=true`. Otherwise every email stays in the test mailbox, where nobody gets it. The connection starts with STARTTLS, which mail servers usually offer on port 587. Then remove `mail` from `docker-compose.yml`, because you no longer need the test mailbox.

**Turn off the API docs** with `API_DOCS_ENABLED=false`, unless your API is meant to be public.

**Set `EUREKA_SELF_PRESERVATION=true`**, so that a network fault does not make the naming server forget your services.

**Put HTTPS in front of the gateway**, and do not publish the ports of the services behind it. This matters most for the naming server. A program that registers there as `user-service` would receive people's passwords.

**Decide how long people stay signed in** with `JWT_LIFETIME`, one hour by default. After that they have to sign in again.
