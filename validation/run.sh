#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
java -m jdk.compiler/com.sun.tools.javac.Main -d "$out" app/src/main/java/org/id4/studio/*.java checks/*.java validation/*.java
java -cp "$out" org.id4.studio.CatalogRecovery "$out"
java -cp "$out" org.id4.studio.RecoveryVaultTest "$out"
