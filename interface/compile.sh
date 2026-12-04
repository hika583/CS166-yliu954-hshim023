#!/bin/sh
set -eu

SCRIPT_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
DRIVER_JAR=${JDBC_JAR:-"$SCRIPT_DIR/lib/postgresql-42.7.15.jar"}
case "$DRIVER_JAR" in
    /*) ;;
    *) DRIVER_JAR="$(pwd)/$DRIVER_JAR" ;;
esac
DB_USER=${DB_USER:-${USER:?USER must be set}}
DB_NAME=${DB_NAME:-"${DB_USER}_project_DB"}
DB_PORT=${PGPORT:-31280}
JAVAC_CMD="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAVA_CMD="${JAVA_HOME:+$JAVA_HOME/bin/}java"
BUILD_DIR="$SCRIPT_DIR/build"

if [ ! -r "$DRIVER_JAR" ]; then
    echo "JDBC driver not found: $DRIVER_JAR" >&2
    exit 1
fi
if ! "$JAVAC_CMD" -version >/dev/null 2>&1; then
    echo "A JDK is required. Put javac on PATH or set JAVA_HOME." >&2
    exit 1
fi

cd "$SCRIPT_DIR"
mkdir -p "$BUILD_DIR"
if [ "$#" -gt 1 ]; then
    echo "Usage: ./compile.sh [--setup|--gui|--test|--gui-test|--access-test]" >&2
    exit 1
fi
TESTS="$SCRIPT_DIR/../tests/java"
case "${1:-}" in
    '')            MAIN=EmbeddedSQL; set -- GradeDatabase.java EmbeddedSQL.java ;;
    --setup)       MAIN=AccountSetup; set -- GradeDatabase.java AccountSetup.java ;;
    --gui)         MAIN=GradeExplorer; set -- GradeDatabase.java GradeExplorer.java ;;
    --test)        MAIN=IntegrationTest; set -- GradeDatabase.java EmbeddedSQL.java "$TESTS/IntegrationTest.java" ;;
    --gui-test)    MAIN=GuiIntegrationTest; set -- GradeDatabase.java GradeExplorer.java "$TESTS/GuiIntegrationTest.java" ;;
    --access-test) MAIN=AccessIntegrationTest; set -- GradeDatabase.java "$TESTS/AccessIntegrationTest.java" ;;
    *) echo "Usage: ./compile.sh [--setup|--gui|--test|--gui-test|--access-test]" >&2; exit 1 ;;
esac
"$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" "$@"
exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" "$MAIN" "$DB_NAME" "$DB_PORT" "$DB_USER"
