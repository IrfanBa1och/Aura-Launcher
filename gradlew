#!/usr/bin/env sh

APP_HOME=$(
    cd -P -- "$(dirname -- "$0")" && pwd -P
) || exit 1

APP_BASE_NAME=${0##*/}
APP_MAX_WARN_COUNT=4

warn () {
    echo "$*"
} >&2

die () {
    echo
    echo "$*"
    echo
    exit 1
} >&2

DEFAULT_JVM_OPTS="-Xmx64m -Xms64m"

if [ -n "$JAVA_HOME" ] ; then
    JAVA_EXE="$JAVA_HOME/bin/java"
    if [ ! -x "$JAVA_EXE" ] ; then
        die "ERROR: JAVA_HOME is set to an invalid directory: $JAVA_HOME"
    fi
else
    JAVA_EXE="java"
    if ! command -v "$JAVA_EXE" >/dev/null 2>&1 ; then
        die "ERROR: JAVA_HOME is not set and no 'java' command could be found in your PATH."
    fi
fi

MAX_FD=$(ulimit -H -n 2>/dev/null || ulimit -n 2>/dev/null || true)
if [ -n "$MAX_FD" ] ; then
    case "$MAX_FD" in
        [0-9]*)
            if [ "$MAX_FD" -gt 1024 ] ; then
                MAX_FD=1024
            fi
            ulimit -n "$MAX_FD" >/dev/null 2>&1 || true
            ;;
    esac
fi

exec "$JAVA_EXE" $DEFAULT_JVM_OPTS \
    "-Dorg.gradle.appname=$APP_BASE_NAME" \
    -classpath "$APP_HOME/gradle/wrapper/gradle-wrapper.jar" \
    org.gradle.wrapper.GradleWrapperMain \
    "$@"
