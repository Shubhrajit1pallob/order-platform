#!/bin/bash
# Runs once, on first start with an empty volume (docker-entrypoint-initdb.d).
# One database + one owner role per service: services can't read each other's tables.
set -euo pipefail

create_db() {
  local db=$1 user=$2 password=$3
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<-SQL
    CREATE ROLE ${user} LOGIN PASSWORD '${password}';
    CREATE DATABASE ${db} OWNER ${user};
    REVOKE ALL ON DATABASE ${db} FROM PUBLIC;
SQL
}

create_db auth_db      auth_user      "$AUTH_DB_PASSWORD"
create_db order_db     order_user     "$ORDER_DB_PASSWORD"
create_db inventory_db inventory_user "$INVENTORY_DB_PASSWORD"
