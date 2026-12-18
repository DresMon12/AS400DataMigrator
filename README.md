# AS400 Data Migrator — Aplicación de escritorio (Java 8 + JT400)

Aplicación gráfica de escritorio (**Swing**) compatible con **Java 8 y superiores** para transferir datos por lotes en streaming entre servidores **IBM i (DB2 for i)**, usando el driver oficial **JT400 (`jt400.jar`)** de forma nativa y sin librerías externas adicionales ni controladores ODBC.

---

## Cómo compilar y ejecutar (Windows)

1. Coloca tu archivo **`jt400.jar`** en la raíz del proyecto o dentro de **`lib/jt400.jar`** (también se detecta automáticamente si ya está en el *classpath*).
2. Ejecuta **`run.bat`** (o compila manualmente con **`build.bat`**).
   * `build.bat` compila el proyecto con destino Java 8, incluye **`version.txt`** dentro del JAR y genera **`AS400DataMigrator.jar`**.
   * Después puedes abrir directamente **`AS400DataMigrator.jar`** con doble clic (o copiar únicamente `AS400DataMigrator.jar` + `jt400.jar` a cualquier otro equipo que tenga Java instalado).
   * Para ver errores por consola si algo falla al iniciar: `run.bat --console`.

## En Linux / macOS

```bash
chmod +x build.sh run.sh
./build.sh
./run.sh
```

También puedes ejecutar el JAR directamente con:

```bash
java -jar AS400DataMigrator.jar
```

---

## Abrir en IntelliJ IDEA

1. Abre la carpeta del proyecto en IntelliJ IDEA (**File → Open**).
2. Marca `src` como **Sources Root** si no se detecta automáticamente (clic derecho en `src` → **Mark Directory as → Sources Root**).
3. Configura el Project SDK en **Java 8** (o superior con bytecode 8).
4. Ejecuta `Main`. **No necesitas agregar `jt400.jar` para compilar** porque el driver se carga dinámicamente en tiempo de ejecución desde el classpath o desde la raíz / `lib/`.

---

## Configuración de servidores (`servers.properties`)

* Usa el botón **Gestionar servidores** dentro de la ventana para agregar, editar o eliminar alias de servidores IBM i.
* Usa **Guardar preferencias** para conservar el tamaño de lote y las casillas de opciones (`COMMIT/ROLLBACK`, columnas explícitas en `INSERT`, recorte de `CHAR`, reemplazo de `NULL` por defecto).
* Las reglas de reemplazo de valores `NULL` por columna configuradas desde el diálogo gráfico (`NullDefaultsDialog`) se guardan localmente en **`servers.properties`** con el prefijo `migration.null.default.<COLUMNA>=<VALOR>`.
* Los alias, preferencias y reglas se guardan únicamente en **`servers.properties`** local (excluido por `.gitignore`).
* **Nunca se guardan contraseñas en disco.**
* `servers.properties.example` contiene IPs ficticias (`192.0.2.x`) seguras para subir a GitHub.

---

## Funcionalidades incluidas

* **Streaming real por lotes (`PreparedStatement.addBatch()` / `executeBatch()`):** sin cargar todos los registros en RAM durante la migración, con valores `NULL` reales (o valores por defecto configurados por columna), soporte para fechas, horas, timestamps, decimales empaquetados/zonados (`BigDecimal`) y tipos binarios (`BLOB`/`BINARY`/`VARBINARY`).
* **Carga dinámica de `jt400.jar`:** detecta el driver en el *classpath*, en la ruta configurada en `servers.properties` (`jdbc.jt400.path`), en la raíz del proyecto o en `lib/jt400.jar`.
* **Transacciones atómicas opcionales (`COMMIT` / `ROLLBACK`):** con diagnóstico específico para `SQL7008` (archivo sin *journaling*), `SQL0204` (tabla inexistente), `SQL0803` (clave duplicada) y `SQL0117` (columnas no coinciden).
* **Opciones útiles para IBM i:**
  * Incluir nombres de columna explícitos en el `INSERT`.
  * Recortar espacios de relleno en campos `CHAR`/`NCHAR` (`rtrim`).
  * Reemplazo parametrizable de valores `NULL` por columna para evitar errores `SQL0407`: permite activar o desactivar sustituciones, agregar, editar o eliminar reglas (`migration.null.default.<COLUMNA>=<VALOR>`) desde el diálogo `NullDefaultsDialog` y cargar nombres de columnas directamente desde la última vista previa.
  * Parámetros JDBC extra desde `servers.properties` (`jdbc.extra.params`, ej. `translate binary=true;date format=iso`).
  * Intercambio rápido entre servidor origen y destino (`⇄`).
* **Vista previa (`F5`) y exportación nativa a Excel (`.xlsx`):**
  * Tabla con tipo SQL por columna y valores `<NULL>` resaltados.
  * Límite configurable (`0 = todos` los registros).
  * Exportación **`.xlsx` nativa** (Office Open XML sin librerías externas) con encabezados congelados, autofiltro, estilos tipo cebra y sanitización de caracteres de control XML inválidos frecuentes en campos `CHAR` de IBM i.
* **Carga de archivos `.sql`:** soporte UTF-8 con respaldo automático a Windows-1252, más deshacer/rehacer (`Ctrl+Z` / `Ctrl+Y`).
* **Verificación automática de actualizaciones:** al abrir la aplicación consulta `version.txt` en GitHub en segundo plano. Si hay una versión más reciente, muestra un aviso con la versión actual, la nueva y un botón para abrir el repositorio en el navegador.
* **Interfaz responsiva (`SwingWorker`):** pruebas de conexión, vista previa, exportación a Excel y migración en segundo plano con botón **Cancelar**, barra de progreso, métricas en vivo (leídos, insertados, lotes, tiempo y filas/s) y registro (log) con colores, copia y guardado a archivo.
* **Validaciones estrictas:** consultas `SELECT`/`WITH` únicamente, formato `LIBRERIA.ARCHIVO`, vaciado garantizado del último lote incompleto, límite exacto de filas (`0 = todos`) y `prompt=false` forzado en la URL JDBC para evitar cuadros gráficos de JT400.

### Atajos de teclado

| Atajo | Acción |
| :--- | :--- |
| `F5` | Previsualizar datos de la consulta |
| `Ctrl + Enter` | Iniciar migración |
| `Ctrl + Z` / `Ctrl + Y` | Deshacer / Rehacer en el editor SQL |

---

## Estructura del proyecto

```text
AS400DataMigrator/
├── AS400DataMigrator.jar        # Ejecutable compilado (versionado vía .gitignore)
├── build.bat / run.bat          # Compilación y ejecución en Windows
├── build.sh / run.sh            # Compilación y ejecución en Linux / macOS
├── version.txt                  # Versión actual de la aplicación (ej. 2.0.0)
├── servers.properties.example   # Plantilla segura sin IPs reales
├── META-INF/MANIFEST.MF         # Manifiesto del JAR ejecutable
├── lib/                         # Ubicación opcional para jt400.jar
└── src/
    ├── Main.java
    ├── config/
    │   └── AppConfig.java
    ├── db/
    │   └── As400ConnectionFactory.java
    ├── model/
    │   ├── MigrationOptions.java
    │   ├── MigrationStats.java
    │   ├── PreviewResult.java
    │   ├── ServerAlias.java
    │   └── ServerCredentials.java
    ├── service/
    │   ├── DataMigrator.java
    │   ├── SqlValidator.java
    │   ├── UpdateChecker.java
    │   └── XlsxExporter.java
    └── ui/
        ├── DesktopAppFrame.java
        ├── NullDefaultsDialog.java
        ├── ServerManagerDialog.java
        └── UiTheme.java
```
