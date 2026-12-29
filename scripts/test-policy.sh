#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac -d "$work" app/src/main/java/ie/dory/pocket/InferencePolicy.java scripts/tests/InferencePolicyTest.java
java -cp "$work" ie.dory.pocket.InferencePolicyTest
