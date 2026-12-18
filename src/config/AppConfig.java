package config;

import model.ServerAlias;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

public class AppConfig {
    public static final String DEFAULT_CONFIG_FILE = "servers.properties";
    public static final String EXAMPLE_CONFIG_FILE = "servers.properties.example";
    public static final String NULL_DEFAULT_PREFIX = "migration.null.default.";

    private String jt400Path = "jt400.jar";
    private String extraJdbcParams = "";
    private int batchSize = 100;
    private boolean useTransactions = true;
    private boolean includeColumnNames = false;
    private boolean trimStrings = false;
    private boolean applyNullDefaults = true;
    private Map<String, String> nullDefaults = new LinkedHashMap<String, String>();
    private List<ServerAlias> servers = new ArrayList<ServerAlias>();

    public static class LoadResult {
        private final AppConfig config;
        private final String sourceDescription;

        public LoadResult(AppConfig config, String sourceDescription) {
            this.config = config;
            this.sourceDescription = sourceDescription;
        }

        public AppConfig getConfig() {
            return config;
        }

        public String getSourceDescription() {
            return sourceDescription;
        }
    }

    public static LoadResult load(Path configPath) {
        Path target = null;
        String sourceDesc;

        if (configPath != null && Files.exists(configPath)) {
            target = configPath;
            sourceDesc = configPath.toAbsolutePath().toString();
        } else if (configPath != null) {
            Path examplePath = configPath.resolveSibling(EXAMPLE_CONFIG_FILE);
            if (Files.exists(examplePath)) {
                target = examplePath;
                sourceDesc = EXAMPLE_CONFIG_FILE + " (plantilla; al guardar se creara " + DEFAULT_CONFIG_FILE + ")";
            } else {
                return new LoadResult(new AppConfig(), "valores por defecto (sin " + DEFAULT_CONFIG_FILE + ")");
            }
        } else {
            return new LoadResult(new AppConfig(), "valores por defecto");
        }

        Properties props = new Properties();
        try (InputStream is = Files.newInputStream(target);
             InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException e) {
            return new LoadResult(
                    new AppConfig(),
                    "valores por defecto (error leyendo " + target.getFileName() + ": " + e.getMessage() + ")"
            );
        }

        AppConfig cfg = new AppConfig();
        cfg.setJt400Path(props.getProperty("jdbc.jt400.path", "jt400.jar"));
        cfg.setExtraJdbcParams(props.getProperty("jdbc.extra.params", ""));
        cfg.setBatchSize(parsePositiveInt(props.getProperty("migration.batch.size"), 100));
        cfg.setUseTransactions(parseBoolean(props.getProperty("migration.use.transactions"), true));
        cfg.setIncludeColumnNames(parseBoolean(props.getProperty("migration.include.columns"), false));
        cfg.setTrimStrings(parseBoolean(props.getProperty("migration.trim.strings"), false));
        cfg.setApplyNullDefaults(parseBoolean(props.getProperty("migration.apply.null.defaults"), true));
        cfg.setNullDefaults(parseNullDefaults(props));
        cfg.setServers(parseServers(props));

        return new LoadResult(cfg, sourceDesc);
    }

    public void save(Path configPath) throws IOException {
        Path parent = configPath.toAbsolutePath().getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }

        Path tmpFile = configPath.resolveSibling(configPath.getFileName().toString() + ".tmp");
        try (OutputStream os = Files.newOutputStream(tmpFile);
             OutputStreamWriter osw = new OutputStreamWriter(os, StandardCharsets.UTF_8);
             BufferedWriter writer = new BufferedWriter(osw)) {

            writer.write("# Configuracion local de AS400 Data Migrator (NO se guardan contrasenas)");
            writer.newLine();
            writeProperty(writer, "jdbc.jt400.path", jt400Path);
            writeProperty(writer, "jdbc.extra.params", extraJdbcParams);
            writer.newLine();
            writeProperty(writer, "migration.batch.size", String.valueOf(Math.max(1, batchSize)));
            writeProperty(writer, "migration.use.transactions", String.valueOf(useTransactions));
            writeProperty(writer, "migration.include.columns", String.valueOf(includeColumnNames));
            writeProperty(writer, "migration.trim.strings", String.valueOf(trimStrings));
            writeProperty(writer, "migration.apply.null.defaults", String.valueOf(applyNullDefaults));
            writer.newLine();

            writer.write("# Reglas de reemplazo para valores NULL (evita SQL0407): " + NULL_DEFAULT_PREFIX + "<COLUMNA>=<VALOR>");
            writer.newLine();
            for (Map.Entry<String, String> entry : nullDefaults.entrySet()) {
                String col = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
                if (col.isEmpty()) {
                    continue;
                }
                writeProperty(writer, NULL_DEFAULT_PREFIX + col, entry.getValue() == null ? "" : entry.getValue());
            }
            writer.newLine();

            int idx = 1;
            for (ServerAlias srv : servers) {
                if (srv.getAlias().isEmpty() || srv.getHost().isEmpty()) {
                    continue;
                }
                writeProperty(writer, "server." + idx + ".alias", srv.getAlias());
                writeProperty(writer, "server." + idx + ".host", srv.getHost());
                writeProperty(writer, "server." + idx + ".user", srv.getDefaultUser());
                idx++;
            }
        }

        try {
            Files.move(tmpFile, configPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmpFile, configPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void writeProperty(BufferedWriter writer, String key, String value) throws IOException {
        String safeVal = value == null ? "" : value.replace("\\", "\\\\")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
        // Evita que Properties.load() descarte espacios iniciales (ej. default " " en columnas CHAR)
        if (!safeVal.isEmpty() && safeVal.charAt(0) == ' ') {
            safeVal = "\\" + safeVal;
        }
        writer.write(key);
        writer.write('=');
        writer.write(safeVal);
        writer.newLine();
    }

    private static Map<String, String> parseNullDefaults(Properties props) {
        List<String> matchingKeys = new ArrayList<String>();
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith(NULL_DEFAULT_PREFIX)) {
                String col = key.substring(NULL_DEFAULT_PREFIX.length()).trim();
                if (!col.isEmpty()) {
                    matchingKeys.add(key);
                }
            }
        }

        Collections.sort(matchingKeys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return a.compareToIgnoreCase(b);
            }
        });

        Map<String, String> result = new LinkedHashMap<String, String>();
        for (String key : matchingKeys) {
            String col = key.substring(NULL_DEFAULT_PREFIX.length()).trim().toUpperCase(Locale.ROOT);
            if (!col.isEmpty()) {
                result.put(col, props.getProperty(key, ""));
            }
        }
        return result;
    }

    private static List<ServerAlias> parseServers(Properties props) {
        Set<String> ids = new HashSet<String>();
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("server.") && (key.endsWith(".host") || key.endsWith(".ip"))) {
                String suffix = key.endsWith(".host") ? ".host" : ".ip";
                String id = key.substring("server.".length(), key.length() - suffix.length()).trim();
                if (!id.isEmpty()) {
                    ids.add(id);
                }
            }
        }

        List<String> sortedIds = new ArrayList<String>(ids);
        Collections.sort(sortedIds, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                try {
                    return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
                } catch (NumberFormatException ex) {
                    return a.compareTo(b);
                }
            }
        });

        List<ServerAlias> result = new ArrayList<ServerAlias>();
        for (String id : sortedIds) {
            String host = props.getProperty("server." + id + ".host");
            if (host == null || host.trim().isEmpty()) {
                host = props.getProperty("server." + id + ".ip", "");
            }
            host = host.trim();
            if (host.isEmpty()) {
                continue;
            }
            String alias = props.getProperty("server." + id + ".alias");
            if (alias == null || alias.trim().isEmpty()) {
                alias = props.getProperty("server." + id + ".name", "Servidor " + id);
            }
            String user = props.getProperty("server." + id + ".user", "");
            result.add(new ServerAlias(alias, host, user));
        }
        return result;
    }

    private static int parsePositiveInt(String raw, int fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            return val > 0 ? val : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean parseBoolean(String raw, boolean fallback) {
        if (raw == null || raw.trim().isEmpty()) {
            return fallback;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        if ("true".equals(normalized) || "si".equals(normalized) || "s".equals(normalized) || "1".equals(normalized)) {
            return true;
        }
        if ("false".equals(normalized) || "no".equals(normalized) || "n".equals(normalized) || "0".equals(normalized)) {
            return false;
        }
        return fallback;
    }

    public String getJt400Path() {
        return jt400Path;
    }

    public void setJt400Path(String jt400Path) {
        this.jt400Path = jt400Path == null ? "jt400.jar" : jt400Path.trim();
    }

    public String getExtraJdbcParams() {
        return extraJdbcParams;
    }

    public void setExtraJdbcParams(String extraJdbcParams) {
        this.extraJdbcParams = extraJdbcParams == null ? "" : extraJdbcParams.trim();
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize > 0 ? batchSize : 100;
    }

    public boolean isUseTransactions() {
        return useTransactions;
    }

    public void setUseTransactions(boolean useTransactions) {
        this.useTransactions = useTransactions;
    }

    public boolean isIncludeColumnNames() {
        return includeColumnNames;
    }

    public void setIncludeColumnNames(boolean includeColumnNames) {
        this.includeColumnNames = includeColumnNames;
    }

    public boolean isTrimStrings() {
        return trimStrings;
    }

    public void setTrimStrings(boolean trimStrings) {
        this.trimStrings = trimStrings;
    }

    public boolean isApplyNullDefaults() {
        return applyNullDefaults;
    }

    public void setApplyNullDefaults(boolean applyNullDefaults) {
        this.applyNullDefaults = applyNullDefaults;
    }

    public Map<String, String> getNullDefaults() {
        return new LinkedHashMap<String, String>(nullDefaults);
    }

    public void setNullDefaults(Map<String, String> nullDefaults) {
        Map<String, String> normalized = new LinkedHashMap<String, String>();
        if (nullDefaults != null) {
            for (Map.Entry<String, String> entry : nullDefaults.entrySet()) {
                String col = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
                if (!col.isEmpty()) {
                    normalized.put(col, entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }
        this.nullDefaults = normalized;
    }

    public List<ServerAlias> getServers() {
        return new ArrayList<ServerAlias>(servers);
    }

    public void setServers(List<ServerAlias> servers) {
        this.servers = servers == null ? new ArrayList<ServerAlias>() : new ArrayList<ServerAlias>(servers);
    }
}
