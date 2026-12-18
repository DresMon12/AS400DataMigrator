# AS400 Data Migrator — Aplicación de escritorio (Java 8 + JT400)

Reescritura completa del script de consola en Java como aplicación gráfica de escritorio (**Swing**) compatible con **Java 8 y superiores**, usando el driver oficial **JT400 (`jt400.jar`)** de forma nativa (sin puentes externos ni instalación de controladores ODBC).

## Cómo compilar y ejecutar en 2 pasos (Windows)

1. Copia tu archivo **`jt400.jar`** dentro de esta misma carpeta (`AS400DataMigrator-Java8/`).
   *(También puedes dejarlo en otro lugar y seleccionarlo con el botón **Buscar...** dentro de la ventana.)*
2. Haz doble clic en **`run.bat`**.
   - La primera vez compilará automáticamente las clases Java 8 y generará **`AS400DataMigrator.jar`**.
   - Después puedes abrir directamente **`AS400DataMigrator.jar`** con doble clic (o copiar únicamente `AS400DataMigrator.jar` + `jt400.jar` a cualquier otro equipo que solo tenga Java instalado).
   - Para ver errores por consola si algo falla al iniciar: `run.bat --console`.

Para recompilar manualmente después de editar el código: ejecuta **`build.bat`**.

## En Linux / macOS

```bash
chmod +x build.sh run.sh
./run.sh
```

## Abrir en IntelliJ IDEA

1. Abre la carpeta `AS400DataMigrator-Java8` en IntelliJ IDEA (**File → Open**).
2. Marca `src` como **Sources Root** si no se detecta automáticamente (clic derecho en `src` → **Mark Directory as → Sources Root**).
3. Configura el Project SDK en **Java 8** (o superior con bytecode 8).
4. Ejecuta `Main`. **No necesitas agregar `jt400.jar` para compilar** porque el driver se carga dinámicamente en tiempo de ejecución desde el classpath o desde la ruta indicada en la aplicación.

## Configuración de servidores (`servers.properties`)

- Usa el botón **Gestionar servidores** dentro de la ventana para agregar, editar o eliminar alias (por ejemplo Medellín, Nacional, Calidad, Desarrollo).
- Los alias se guardan únicamente en **`servers.properties`** local (excluido por `.gitignore`).
- **Nunca se guardan contraseñas en disco.**
- `servers.properties.example` contiene IPs ficticias (`192.0.2.x`) seguras para subir a GitHub.

## Funcionalidades incluidas

- **Streaming real por lotes (`PreparedStatement.addBatch()` / `executeBatch()`):** sin `ArrayList<String>` en RAM, con valores `NULL` reales, soporte para apóstrofos, fechas, decimales empaquetados/zonados y tipos binarios.
- **Carga dinámica de `jt400.jar`:** funciona tanto si está en el classpath como si se selecciona en la ventana, sin requerir recompilar.
- **Transacciones atómicas opcionales (`COMMIT` / `ROLLBACK`):** con diagnóstico específico para `SQL7008` (archivo sin *journaling*), `SQL0204` (tabla inexistente), `SQL0803` (clave duplicada) y `SQL0117` (columnas no coinciden).
- **Opciones útiles para IBM i:** incluir nombres de columna explícitos en el `INSERT`, recortar espacios de relleno en campos `CHAR` (`trim`) y parámetros JDBC extra (ej. `translate binary=true;date format=iso`).
- **Vista previa (`F5`) y exportación CSV:** tabla con tipo SQL por columna, `<NULL>` resaltado y exportación compatible con Excel (UTF-8 con BOM).
- **UI responsiva (`SwingWorker`):** pruebas de conexión, vista previa y migración se ejecutan en segundo plano con botón **Cancelar**, barra de progreso, métricas en vivo y log exportable con colores.
- **Validaciones estrictas:** `SELECT`/`WITH` únicamente, formato `LIBRERIA.ARCHIVO`, vaciado garantizado del último lote incompleto, límite exacto de filas (`0 = todos`) y `prompt=false` forzado para evitar cuadros gráficos de JT400.

## Estructura del proyecto

```text
AS400DataMigrator-Java8/
├── build.bat / run.bat          # Compilación y ejecución en Windows
├── build.sh / run.sh            # Compilación y ejecución en Linux / macOS
├── servers.properties.example   # Plantilla segura sin IPs reales
├── META-INF/MANIFEST.MF         # Manifiesto del JAR ejecutable
└── src/
    ├── Main.java
    ├── config/AppConfig.java
    ├── db/As400ConnectionFactory.java
    ├── model/
    │   ├── MigrationOptions.java
    │   ├── MigrationStats.java
    │   ├── PreviewResult.java
    │   ├── ServerAlias.java
    │   └── ServerCredentials.java
    ├── service/
    │   ├── DataMigrator.java
    │   └── SqlValidator.java
    └── ui/
        ├── DesktopAppFrame.java
        ├── ServerManagerDialog.java
        └── UiTheme.java
```
