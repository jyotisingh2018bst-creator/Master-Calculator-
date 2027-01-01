#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
D=$(mktemp -d); trap 'rm -rf "$D"' EXIT
javac -d "$D" app/src/main/java/com/example/{VaultCrypto,Calculator}.java tests/CryptoTest.java
java -cp "$D" com.example.CryptoTest
