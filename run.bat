@echo off
setlocal
cd /d "%~dp0"

if not exist "AS400DataMigrator.jar" (
    echo AS400DataMigrator.jar no existe todavia. Compilando automaticamente...
    call "%~dp0build.bat"
    if errorlevel 1 exit /b 1
)

if /i "%~1"=="--console" (
    where java >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] No se encontro 'java' en el PATH.
        pause
        exit /b 1
    )
    java -jar "%~dp0AS400DataMigrator.jar"
    pause
    exit /b 0
)

where javaw >nul 2>&1
if not errorlevel 1 (
    start "" javaw -jar "%~dp0AS400DataMigrator.jar"
    exit /b 0
)

where java >nul 2>&1
if not errorlevel 1 (
    start "" java -jar "%~dp0AS400DataMigrator.jar"
    exit /b 0
)

echo [ERROR] No se encontro Java en el equipo. Instala Java 8 o superior.
pause
exit /b 1
