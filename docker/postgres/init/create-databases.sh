#!/usr/bin/env bash
# Gives each service its own database and login, both named after the service. The password
# comes from <NAME>_DB_PASSWORD, so orders_service uses ORDERS_SERVICE_DB_PASSWORD.
# Runs by itself when the database volume is first created. To add one later:
#   docker compose exec postgres /docker-entrypoint-initdb.d/create-databases.sh orders_service
set -euo pipefail

for name in ${@:-$SERVICE_DATABASES}; do
  password="${name^^}_DB_PASSWORD"
  psql -v ON_ERROR_STOP=1 -U "${POSTGRES_USER:-postgres}" -v name="$name" -v password="${!password:?$password is not set}" <<'SQL'
create role :"name" login password :'password';
create database :"name" owner :"name";
revoke connect on database :"name" from public;
SQL
done
