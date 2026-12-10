#!/usr/bin/env sh
set -eu

# Names and passwords reach psql as variables and are quoted as data, never pasted into SQL
create_user_and_database() {
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
    -v name="$1" -v user="$2" -v pw="$3" <<-'EOSQL'
SELECT format('CREATE ROLE %I LOGIN PASSWORD %L', :'user', :'pw')
WHERE NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = :'user') \gexec
SELECT format('CREATE DATABASE %I OWNER %I', :'name', :'user')
WHERE NOT EXISTS (SELECT FROM pg_catalog.pg_database WHERE datname = :'name') \gexec
SELECT format('REVOKE CONNECT ON DATABASE %I FROM PUBLIC', :'name') \gexec
EOSQL
}

create_user_and_database "$IDENTITY_DB_NAME" "$IDENTITY_DB_USERNAME" "$IDENTITY_DB_PASSWORD"
create_user_and_database "$EVENT_DB_NAME" "$EVENT_DB_USERNAME" "$EVENT_DB_PASSWORD"
create_user_and_database "$REGISTRATION_DB_NAME" "$REGISTRATION_DB_USERNAME" "$REGISTRATION_DB_PASSWORD"
create_user_and_database "$NOTIFICATION_DB_NAME" "$NOTIFICATION_DB_USERNAME" "$NOTIFICATION_DB_PASSWORD"
