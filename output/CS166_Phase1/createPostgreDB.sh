#!/bin/bash

DB_NAME="${USER}_project_DB"
DATA_SQL_FILE="${1:-sample_data.sql}"

echo "creating db named ... $DB_NAME"
cs166_createdb "$DB_NAME"
cs166_db_status

cs166_psql "$DB_NAME" < create_tables.sql

if [ -f "$DATA_SQL_FILE" ]; then
    cs166_psql "$DB_NAME" < "$DATA_SQL_FILE"
else
    echo "Warning: $DATA_SQL_FILE not found; skipping sample data load."
fi