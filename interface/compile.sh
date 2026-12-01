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
if [ "${1:-}" = "--setup" ] || [ "${1:-}" = "--access-test" ]; then
    if [ "$#" -ne 1 ]; then
        echo "Usage: ./compile.sh [--setup|--gui|--test|--gui-test|--access-test]" >&2
        exit 1
    fi
    if [ "$1" = "--setup" ]; then
        "$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" GradeDatabase.java AccountSetup.java
        exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" AccountSetup "$DB_NAME" "$DB_PORT" "$DB_USER"
    fi
    "$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" GradeDatabase.java AccessIntegrationTest.java
    exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" AccessIntegrationTest "$DB_NAME" "$DB_PORT" "$DB_USER"
fi
if [ "${1:-}" = "--gui" ] || [ "${1:-}" = "--gui-test" ]; then
    if [ "$#" -ne 1 ]; then
        echo "Usage: ./compile.sh [--setup|--gui|--test|--gui-test|--access-test]" >&2
        exit 1
    fi
    if [ "$1" = "--gui-test" ]; then
        "$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" GradeDatabase.java GradeExplorer.java GuiIntegrationTest.java
        exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" GuiIntegrationTest "$DB_NAME" "$DB_PORT" "$DB_USER"
    fi
    "$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" GradeDatabase.java GradeExplorer.java
    exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" GradeExplorer "$DB_NAME" "$DB_PORT" "$DB_USER"
fi
if [ "${1:-}" = "--test" ]; then
    "$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" EmbeddedSQL.java IntegrationTest.java
    exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" IntegrationTest "$DB_NAME" "$DB_PORT" "$DB_USER"
fi
if [ "$#" -ne 0 ]; then
    echo "Usage: ./compile.sh [--setup|--gui|--test|--gui-test|--access-test]" >&2
    exit 1
fi
"$JAVAC_CMD" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -cp "$DRIVER_JAR" -d "$BUILD_DIR" EmbeddedSQL.java
exec "$JAVA_CMD" -cp "$BUILD_DIR:$DRIVER_JAR" EmbeddedSQL "$DB_NAME" "$DB_PORT" "$DB_USER"
