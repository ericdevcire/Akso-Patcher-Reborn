#!/bin/bash
# Recompile akso-fix.jar from src/ against the Axoloti.jar shipped in Akso.app.
# usage: app-fix/build.sh [/path/to/Akso.app]
set -euo pipefail
APP="${1:-/Applications/Akso.app}"
HERE="$(cd "$(dirname "$0")" && pwd)"
JAR="$APP/Contents/Resources/Axoloti.jar"
[ -f "$JAR" ] || { echo "Axoloti.jar not found: $JAR" >&2; exit 1; }

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
# --release 8: the class must load in the app's bundled JRE (11) and match Axoloti.jar's bytecode level.
find "$HERE/src" -name '*.java' -print0 | xargs -0 javac --release 8 -nowarn -cp "$JAR" -d "$TMP"
jar cf "$HERE/akso-fix.jar" -C "$TMP" .
echo "OK: $HERE/akso-fix.jar"
