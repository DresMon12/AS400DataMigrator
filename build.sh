#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

if ! command -v javac >/dev/null 2>&1; then
    echo "[ERROR] No se encontro 'javac' en el PATH."
    echo "Instala un JDK 8 o superior (por ejemplo Eclipse Temurin JDK) o abre el proyecto en IntelliJ IDEA."
    exit 1
fi

if ! command -v jar >/dev/null 2>&1; then
    echo "[ERROR] No se encontro 'jar' en el PATH."
    echo "Verifica que JAVA_HOME/bin este en tu variable PATH."
    exit 1
fi

if javac -help 2>&1 | grep -- "--release" >/dev/null; then
    JAVA_TARGET=(--release 8)
else
    JAVA_TARGET=(-source 8 -target 8)
fi

rm -rf "build/classes"
mkdir -p "build/classes"

echo "[1/2] Compilando AS400 Data Migrator (${JAVA_TARGET[*]})..."
if ! javac -encoding UTF-8 -Xlint:-options "${JAVA_TARGET[@]}" -sourcepath src -d "build/classes" \
    src/Main.java \
    src/config/AppConfig.java \
    src/db/As400ConnectionFactory.java \
    src/model/MigrationOptions.java \
    src/model/MigrationStats.java \
    src/model/PreviewResult.java \
    src/model/ServerAlias.java \
    src/model/ServerCredentials.java \
    src/service/DataMigrator.java \
    src/service/SqlValidator.java \
    src/service/UpdateChecker.java \
    src/service/XlsxExporter.java \
    src/ui/DesktopAppFrame.java \
    src/ui/NullDefaultsDialog.java \
    src/ui/ServerManagerDialog.java \
    src/ui/UiTheme.java; then
    echo "[ERROR] Fallo la compilacion. Revisa los mensajes anteriores."
    exit 1
fi

if [[ -f "version.txt" ]]; then
    if ! cp -f "version.txt" "build/classes/version.txt"; then
        echo "[WARN] No se pudo copiar 'version.txt' a build/classes; se usara la version por defecto."
    fi
else
    echo "[WARN] No se encontro 'version.txt' en la raiz; se usara la version por defecto."
fi

echo "[2/2] Empaquetando AS400DataMigrator.jar..."
if ! jar cfm "AS400DataMigrator.jar" "META-INF/MANIFEST.MF" -C "build/classes" .; then
    echo "[ERROR] Fallo la creacion del archivo JAR."
    exit 1
fi

echo
echo "[OK] Generado: $(pwd)/AS400DataMigrator.jar"
echo "Coloca 'jt400.jar' junto a AS400DataMigrator.jar (o seleccionalo con 'Buscar...' en la ventana)."
echo "Puedes ejecutarlo con doble clic en AS400DataMigrator.jar o usando: java -jar AS400DataMigrator.jar"
echo
exit 0
