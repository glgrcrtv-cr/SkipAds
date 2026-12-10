#!/bin/sh
# Pruebas JVM del paquete com.vindroid.skipads.filter (sin SDK de Android).
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
if [ -z "$JUNIT_CP" ]; then
    LIB=$(ls -d /opt/gradle-*/lib 2>/dev/null | head -1)
    JUNIT_CP="$LIB/junit-4.13.2.jar:$LIB/hamcrest-core-1.3.jar"
fi
OUT=${FILTER_BUILD:-/tmp/filter-build}
rm -rf "$OUT" && mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -cp "$JUNIT_CP" -d "$OUT" \
    "$ROOT"/app/src/main/java/com/vindroid/skipads/filter/*.java \
    "$ROOT"/app/src/test/java/com/vindroid/skipads/filter/*.java
TESTS=$(cd "$OUT" && find . -name '*Test.class' | sed 's|^\./||;s|\.class$||;s|/|.|g' | sort)
java -cp "$OUT:$JUNIT_CP" org.junit.runner.JUnitCore $TESTS
