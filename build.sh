#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if ! command -v javac >/dev/null 2>&1 || ! command -v jar >/dev/null 2>&1; then
    echo "[ERROR] Se requiere un JDK (javac y jar) en el PATH."
    exit 1
fi

if javac -help 2>&1 | grep -q -- "--release"; then
    JAVA_TARGET=(--release 8)
else
    JAVA_TARGET=(-source 8 -target 8)
fi

rm -rf build/classes
mkdir -p build/classes

echo "[1/2] Compilando AS400 Data Migrator (${JAVA_TARGET[*]})..."
javac -encoding UTF-8 "${JAVA_TARGET[@]}" -d build/classes     src/Main.java     src/config/AppConfig.java     src/db/As400ConnectionFactory.java     src/model/MigrationOptions.java     src/model/MigrationStats.java     src/model/PreviewResult.java     src/model/ServerAlias.java     src/model/ServerCredentials.java     src/service/DataMigrator.java     src/service/SqlValidator.java     src/ui/DesktopAppFrame.java     src/ui/ServerManagerDialog.java     src/ui/UiTheme.java

echo "[2/2] Empaquetando AS400DataMigrator.jar..."
jar cfm AS400DataMigrator.jar META-INF/MANIFEST.MF -C build/classes .

echo "[OK] Generado: $(pwd)/AS400DataMigrator.jar"
echo "Coloca jt400.jar en esta misma carpeta (o seleccionalo con 'Buscar...' en la ventana)."
