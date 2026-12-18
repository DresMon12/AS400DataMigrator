@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"

where javac >nul 2>&1
if errorlevel 1 (
    echo [ERROR] No se encontro 'javac' en el PATH.
    echo Instala un JDK 8 o superior ^(por ejemplo Eclipse Temurin JDK^) o abre el proyecto en IntelliJ IDEA.
    pause
    exit /b 1
)

where jar >nul 2>&1
if errorlevel 1 (
    echo [ERROR] No se encontro 'jar' en el PATH.
    echo Verifica que JAVA_HOME\bin este en tu variable PATH.
    pause
    exit /b 1
)

set "JAVA_TARGET=-source 8 -target 8"
javac -help 2>&1 | findstr /C:"--release" >nul
if not errorlevel 1 (
    set "JAVA_TARGET=--release 8"
)

if exist "build\classes" rmdir /s /q "build\classes"
mkdir "build\classes"

echo [1/2] Compilando AS400 Data Migrator ^(%JAVA_TARGET%^)...
javac -encoding UTF-8 -Xlint:-options %JAVA_TARGET% -sourcepath src -d "build\classes" ^
    src\Main.java ^
    src\config\AppConfig.java ^
    src\db\As400ConnectionFactory.java ^
    src\model\MigrationOptions.java ^
    src\model\MigrationStats.java ^
    src\model\PreviewResult.java ^
    src\model\ServerAlias.java ^
    src\model\ServerCredentials.java ^
    src\service\DataMigrator.java ^
    src\service\SqlValidator.java ^
    src\service\UpdateChecker.java ^
    src\service\XlsxExporter.java ^
    src\ui\DesktopAppFrame.java ^
    src\ui\NullDefaultsDialog.java ^
    src\ui\ServerManagerDialog.java ^
    src\ui\UiTheme.java

if errorlevel 1 (
    echo [ERROR] Fallo la compilacion. Revisa los mensajes anteriores.
    pause
    exit /b 1
)

if exist "version.txt" (
    copy /Y "version.txt" "build\classes\version.txt" >nul
    if errorlevel 1 (
        echo [WARN] No se pudo copiar 'version.txt' a build\classes; se usara la version por defecto.
    )
) else (
    echo [WARN] No se encontro 'version.txt' en la raiz; se usara la version por defecto.
)

echo [2/2] Empaquetando AS400DataMigrator.jar...
jar cfm "AS400DataMigrator.jar" "META-INF\MANIFEST.MF" -C "build\classes" .
if errorlevel 1 (
    echo [ERROR] Fallo la creacion del archivo JAR.
    pause
    exit /b 1
)

echo.
echo [OK] Generado: %~dp0AS400DataMigrator.jar
echo Coloca 'jt400.jar' junto a AS400DataMigrator.jar ^(o seleccionalo con 'Buscar...' en la ventana^).
echo Puedes ejecutarlo con doble clic en AS400DataMigrator.jar o usando run.bat.
echo.
exit /b 0
