#!/bin/sh
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
DRIVER_JAR="$SCRIPT_DIR/pg73jdbc3.jar"
DB_USER=${USER:?USER must be set}
DB_NAME="${DB_USER}_project_DB"
DB_PORT=${PGPORT:-31280}

cd "$SCRIPT_DIR"
javac -cp "$DRIVER_JAR" EmbeddedSQL.java
exec java -cp ".:$DRIVER_JAR" EmbeddedSQL "$DB_NAME" "$DB_PORT" "$DB_USER"
