# Upgrading from 1.x

Version 2 changes the database, the way users are recognised, and the example API. Data is not moved automatically.

If you built your project on 1.x, the easiest way is to start from the newest version and bring your own services over one at a time: create each with `./scripts/new-service.sh`, then move your code into it.

## If you only run the kit

```bash
docker compose down        # with the 1.x files, before you update
git pull
cp .env .env.1x            # only if you want to keep your old settings
cp .env.example .env
docker compose up -d --build --wait
```

The 1.x database volume, `mysql-data`, stays on your machine. Delete it yourself when you no longer need it.

## What you need

| | 1.x | 2.0 |
| --- | --- | --- |
| Java | 21 | 25 |
| Spring Boot | 4.0 | 4.2 |
| Spring Cloud | 2025.1 | 2026.0 |
| Database | MySQL 8.4 | PostgreSQL 18 |

Java is only needed to work on the code. Update Spring Boot and Spring Cloud together: Spring Cloud 2025.1 refuses to start on Spring Boot 4.2.

## Settings in `.env`

| 1.x | 2.0 |
| --- | --- |
| `MYSQL_ROOT_PASSWORD` | `POSTGRES_PASSWORD` |
| `DB_PORT` | `POSTGRES_PORT` |
| `DB_USERNAME`, `USER_DB_NAME`, `TEMPLATE_DB_NAME` | Removed. Each service has a database and login named after it |
| `DB_PASSWORD` | `USER_SERVICE_DB_PASSWORD` and `TEMPLATE_SERVICE_DB_PASSWORD` |
| `JWT_SECRET` | `JWT_PRIVATE_KEY_LOCATION`, see [Security](security.md#before-you-go-to-production) |
| `JWT_EXPIRATION_MS=10800000` | `JWT_LIFETIME=3h`. The default is now one hour |
| `CORS_ALLOWED_ORIGINS=*` | A list of addresses. The default allows `localhost:3000` and `localhost:5173` |
| `SPRING_PROFILES_ACTIVE` | `COMPOSE_PROFILES`, which turns on [optional parts](../README.md#optional-parts) |

## API

| 1.x | 2.0 |
| --- | --- |
| `POST /auth/sign-up` | The same path. It answers `201`, and new users can sign in straight away. Passwords have 8 to 64 characters |
| `POST /auth/sign-in` | The same path. The answer also has `expiresInSeconds`, and `currentUser` has a list of `roles` instead of `roleName` |
| `POST /user/get-user-details/{id}` | `GET /user/{id}` |
| `POST /user/get-user-details` | Removed. Use `GET /user/me` for the caller, or `GET /user/{id}` |
| `/template/get-user-details...` | Removed. `/template/notes` is the new example |

Errors now use the Problem Details format, with the content type `application/problem+json`. A wrong password and an unknown user both answer `401`.

## In your own services

| 1.x | 2.0 |
| --- | --- |
| Reading the `session-user` header | A `Caller caller` parameter in the controller method |
| Checking the user type yourself | `@PreAuthorize("hasRole('ADMIN')")` |
| `JWT_SECRET` in each service | Nothing. The `service-common` module gets the public key from the user service |
| `ddl-auto=update` or SQL files run at startup | Flyway files in `db/migration` |
| A `Dockerfile` in each service | One `Dockerfile` for all, in the root folder |
| Gateway routes in Java | Routes in the gateway's `application.yml` |

Everyone has to sign in again after the upgrade, because old tokens are not accepted.

## Moving users

People can keep their passwords. For each row of the old `user` table, add a row to the new `users` table:

- Write the username and email in lower case. The new version looks them up that way, so `JohnDoe` could not sign in otherwise. First check that no two users become the same.
- Put `{bcrypt}` in front of the password hash. The new version uses it to see how the password was stored.
- Set `status` to `ACTIVE` for everyone who may sign in.
- Add a row to `user_roles` with the user's id and the role's name, `USER` or `ADMIN`, without the old `ROLE_` prefix.

For example:

```sql
insert into users (id, name, username, email, password, status, created_at, updated_at)
values (7, 'John Doe', 'johndoe', 'john@example.com', '{bcrypt}$2a$10$...', 'ACTIVE', now(), now());

insert into user_roles (user_id, role) values (7, 'USER');
```

If you keep the old ids, as above, tell the database where to continue. Otherwise new sign-ups fail:

```sql
select setval(pg_get_serial_sequence('users', 'id'), (select max(id) from users));
```

To open the new database, run `docker compose exec postgres psql -U postgres user_service`.
