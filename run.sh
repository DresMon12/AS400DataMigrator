#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if [ ! -f "AS400DataMigrator.jar" ]; then
    echo "AS400DataMigrator.jar no existe todavia. Compilando automaticamente..."
    ./build.sh
fi

if ! command -v java >/dev/null 2>&1; then
    echo "[ERROR] No se encontro Java en el PATH."
    exit 1
fi

exec java -jar "$PWD/AS400DataMigrator.jar"
