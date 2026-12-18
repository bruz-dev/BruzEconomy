#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac --release 21 -d "$out" src/main/java/dev/bruz/economy/core/*.java src/test/java/dev/bruz/economy/core/*.java
java -cp "$out" dev.bruz.economy.core.CoreTest
java -cp "$out" dev.bruz.economy.core.StoreTest
java -cp "$out" dev.bruz.economy.core.ComputerApiTest
if [[ "${1:-}" == simulate ]]; then java -cp "$out" dev.bruz.economy.core.Simulation; fi
