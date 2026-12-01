#!/bin/bash
# Works when executed or sourced from the course shell.
(
set -eu
SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
PROJECT_DIR=$(CDPATH= cd -- "$SCRIPT_DIR/../.." && pwd)
DB_NAME="${USER:?USER must be set}_project_DB"
DATA_SQL_FILE="${1:-$PROJECT_DIR/sql/sample_data.sql}"
if [ ! -r "$DATA_SQL_FILE" ]; then
    echo "Sample data not found: $DATA_SQL_FILE" >&2
    exit 1
fi
# Stop if the database already exists. Never reset retained records here.
cs166_createdb "$DB_NAME"
cs166_psql "$DB_NAME" -v ON_ERROR_STOP=1 -f "$PROJECT_DIR/sql/create_tables.sql"
cs166_psql "$DB_NAME" -v ON_ERROR_STOP=1 -f "$DATA_SQL_FILE"
cs166_psql "$DB_NAME" -v ON_ERROR_STOP=1 -f "$PROJECT_DIR/sql/phase2_features.sql"
cs166_psql "$DB_NAME" -v ON_ERROR_STOP=1 -f "$PROJECT_DIR/sql/create_indexes.sql"
echo "Database ready: $DB_NAME"
)
