package db;

import model.ServerCredentials;
import service.SqlValidator;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class As400ConnectionFactory {
    public static final String JT400_DRIVER_CLASS = "com.ibm.as400.access.AS400JDBCDriver";

    private static volatile String cachedJarKey;
    private static volatile Driver cachedDriver;
    private static volatile URLClassLoader cachedClassLoader;

    private As400ConnectionFactory() {
    }

    public static class DriverStatus {
        private final boolean available;
        private final String description;

        public DriverStatus(boolean available, String description) {
            this.available = available;
            this.description = description;
        }

        public boolean isAvailable() {
            return available;
        }

        public String getDescription() {
            return description;
        }
    }

    public static DriverStatus inspectDriver(String configuredJarPath, Path baseDir) {
        String trimmedPath = configuredJarPath == null ? "" : configuredJarPath.trim();
        boolean isDefaultSpec = trimmedPath.isEmpty() || "jt400.jar".equalsIgnoreCase(trimmedPath);

        if (isDefaultSpec && isDriverOnClasspath()) {
            return new DriverStatus(true, "Disponible en el classpath del proyecto");
        }
        Path explicitJar = findExplicitJar(trimmedPath, baseDir);
        if (explicitJar != null) {
            return new DriverStatus(true, "Encontrado en proyecto: " + explicitJar.toString());
        }
        if (isDriverOnClasspath()) {
            return new DriverStatus(true, "Disponible en el classpath del proyecto");
        }
        Path autoJar = findFallbackJar(baseDir);
        if (autoJar != null) {
            return new DriverStatus(true, "Auto-detectado en proyecto: " + autoJar.toString());
        }
        return new DriverStatus(
                false,
                "jt400.jar no encontrado (colocalo en la raiz del proyecto, en lib/jt400.jar o agregalo al classpath)"
        );
    }

    public static Connection connect(
            ServerCredentials credentials,
            String configuredJarPath,
            String extraJdbcParams,
            Path baseDir,
            boolean autoCommit) throws SQLException {

        String host = SqlValidator.validateHost(credentials.getHost());
        Driver driver = resolveDriver(configuredJarPath, baseDir);

        String url = buildJdbcUrl(host, extraJdbcParams);
        Properties props = new Properties();
        props.setProperty("user", credentials.getUser());
        props.setProperty("password", credentials.getPasswordAsString());

        Connection conn = driver.connect(url, props);
        if (conn == null) {
            throw new SQLException(
                    "El driver JT400 no acepto la URL JDBC o devolvio una conexion nula para " + host + "."
            );
        }

        try {
            conn.setAutoCommit(autoCommit);
        } catch (SQLException ex) {
            try {
                conn.close();
            } catch (SQLException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
        return conn;
    }

    public static String testConnection(
            ServerCredentials credentials,
            String configuredJarPath,
            String extraJdbcParams,
            Path baseDir) throws SQLException {

        try (Connection conn = connect(credentials, configuredJarPath, extraJdbcParams, baseDir, true);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT CURRENT SERVER FROM SYSIBM.SYSDUMMY1")) {
            if (rs.next() && rs.getString(1) != null) {
                return "Conexion exitosa (servidor: " + rs.getString(1).trim() + ")";
            }
            return "Conexion exitosa (" + credentials.getHost() + ")";
        }
    }

    public static String buildJdbcUrl(String host, String extraJdbcParams) {
        StringBuilder url = new StringBuilder("jdbc:as400://").append(host);
        boolean hasPrompt = false;

        if (extraJdbcParams != null && !extraJdbcParams.trim().isEmpty()) {
            String[] tokens = extraJdbcParams.trim().split(";");
            for (String token : tokens) {
                String clean = token.trim();
                if (clean.isEmpty()) {
                    continue;
                }
                if (clean.toLowerCase().startsWith("prompt=")) {
                    hasPrompt = true;
                }
                url.append(';').append(clean);
            }
        }

        // prompt=false evita dialogos graficos de JT400 (evitando dialogos interactivos)
        if (!hasPrompt) {
            url.append(";prompt=false");
        }
        return url.toString();
    }

    private static Driver resolveDriver(String configuredJarPath, Path baseDir) throws SQLException {
        String trimmedPath = configuredJarPath == null ? "" : configuredJarPath.trim();
        boolean isDefaultSpec = trimmedPath.isEmpty() || "jt400.jar".equalsIgnoreCase(trimmedPath);

        // 1. Si se usa la ruta por defecto y JT400 ya esta en el classpath (IntelliJ / MANIFEST.MF), usarlo directo
        if (isDefaultSpec) {
            Driver classpathDriver = tryLoadFromClasspath();
            if (classpathDriver != null) {
                return classpathDriver;
            }
        }

        // 2. Si el usuario indico una ruta especifica que existe (o la ruta por defecto no esta en classpath), cargarla
        Path explicitJar = findExplicitJar(trimmedPath, baseDir);
        if (explicitJar != null) {
            return loadDriverFromJar(explicitJar);
        }

        // 3. Respaldo por classpath si una ruta custom no existia pero JT400 si esta en classpath
        Driver classpathDriver = tryLoadFromClasspath();
        if (classpathDriver != null) {
            return classpathDriver;
        }

        // 4. Buscar en ubicaciones habituales dentro del proyecto (raiz o lib/)
        Path autoJar = findFallbackJar(baseDir);
        if (autoJar != null) {
            return loadDriverFromJar(autoJar);
        }

        String hint = (configuredJarPath == null || configuredJarPath.trim().isEmpty())
                ? "jt400.jar"
                : configuredJarPath.trim();
        throw new SQLException(
                "No se encontro el driver JT400 ('" + hint + "'). "
                        + "Coloca jt400.jar en la raiz del proyecto, en lib/jt400.jar o agregalo al classpath."
        );
    }

    private static boolean isDriverOnClasspath() {
        try {
            Class.forName(JT400_DRIVER_CLASS, false, As400ConnectionFactory.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private static Driver tryLoadFromClasspath() {
        try {
            Class<?> clazz = Class.forName(JT400_DRIVER_CLASS, true, As400ConnectionFactory.class.getClassLoader());
            Object instance = clazz.getDeclaredConstructor().newInstance();
            if (instance instanceof Driver) {
                return (Driver) instance;
            }
        } catch (Exception ignored) {
            return null;
        }
        return null;
    }

    private static synchronized Driver loadDriverFromJar(Path jarPath) throws SQLException {
        try {
            Path normalized = jarPath.toAbsolutePath().normalize();
            long modified = Files.getLastModifiedTime(normalized).toMillis();
            String jarKey = normalized.toString() + "@" + modified;

            if (jarKey.equals(cachedJarKey) && cachedDriver != null) {
                return cachedDriver;
            }

            if (cachedClassLoader != null) {
                try {
                    cachedClassLoader.close();
                } catch (Exception ignored) {
                    // Cierre silencioso al recargar un nuevo jar
                }
            }

            URL jarUrl = normalized.toUri().toURL();
            URLClassLoader loader = new URLClassLoader(
                    new URL[] { jarUrl },
                    As400ConnectionFactory.class.getClassLoader()
            );
            Class<?> clazz = Class.forName(JT400_DRIVER_CLASS, true, loader);
            Object instance = clazz.getDeclaredConstructor().newInstance();
            if (!(instance instanceof Driver)) {
                loader.close();
                throw new SQLException("La clase " + JT400_DRIVER_CLASS + " no implementa java.sql.Driver.");
            }

            cachedJarKey = jarKey;
            cachedClassLoader = loader;
            cachedDriver = (Driver) instance;
            return cachedDriver;
        } catch (SQLException e) {
            throw e;
        } catch (Exception e) {
            throw new SQLException(
                    "No se pudo cargar " + JT400_DRIVER_CLASS + " desde " + jarPath + ": " + e.getMessage(),
                    e
            );
        }
    }

    private static Path findExplicitJar(String configuredJarPath, Path baseDir) {
        if (configuredJarPath == null || configuredJarPath.trim().isEmpty()) {
            return null;
        }
        Path raw = Paths.get(configuredJarPath.trim());
        if (Files.isRegularFile(raw)) {
            return raw.toAbsolutePath().normalize();
        }
        if (baseDir != null && !raw.isAbsolute()) {
            Path relative = baseDir.resolve(raw);
            if (Files.isRegularFile(relative)) {
                return relative.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    private static Path findFallbackJar(Path baseDir) {
        List<Path> roots = new ArrayList<Path>();
        Path cwd = Paths.get("").toAbsolutePath().normalize();
        roots.add(cwd);
        if (baseDir != null) {
            Path normBase = baseDir.toAbsolutePath().normalize();
            if (!roots.contains(normBase)) {
                roots.add(normBase);
            }
            Path parent = normBase.getParent();
            if (parent != null && !roots.contains(parent)) {
                roots.add(parent);
            }
        }

        for (Path root : roots) {
            Path direct = root.resolve("jt400.jar");
            if (Files.isRegularFile(direct)) {
                return direct;
            }
            Path inLib = root.resolve("lib").resolve("jt400.jar");
            if (Files.isRegularFile(inLib)) {
                return inLib;
            }
        }
        return null;
    }
}
