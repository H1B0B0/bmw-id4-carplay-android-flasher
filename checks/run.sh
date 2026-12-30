#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -d "$out" app/src/main/java/org/id4/studio/*.java checks/*.java
java -cp "$out" org.id4.studio.Checks
if [ "$#" -eq 1 ]; then
    java -cp "$out" org.id4.studio.Archive "$1"
fi
