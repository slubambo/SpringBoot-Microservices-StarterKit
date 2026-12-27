# PostgreSQL, with one database and login per service

The kit used MySQL 8.4, with the MySQL driver in one service and the MariaDB driver in another, and every service signed in as root. We moved to PostgreSQL and gave each service its own database and login, so a service can only reach another service's data through its API.

## Considered options

- **Stay on MySQL.** Familiar, but schema changes are not transactional: a migration that fails halfway has to be repaired by hand. PostgreSQL rolls the whole migration back.
- **MariaDB.** The same limitation for a migration as a whole, and fewer hosted offerings to choose from.

## Consequences

- Data from a 1.x installation is not moved. The new stack uses a new volume and leaves the old one alone.
- Entities use standard JPA, so going back to MySQL or MariaDB means changing the driver, the container and the migration files.
