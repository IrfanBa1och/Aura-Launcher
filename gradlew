#!/usr/bin/env sh

#
# Copyright 2015 the original author or authors.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      https://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

##############################################################################
##
##  Gradle start up script for UN*X
##
##############################################################################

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

DEFAULT_JVM_OPTS='"-Xmx64m" "-Xms64m"'

# Determine the Java command to use to start the JVM.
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

# Increase the maximum file descriptors if we can.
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
