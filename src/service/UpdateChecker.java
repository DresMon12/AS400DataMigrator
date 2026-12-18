package service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Verifica si existe una nueva version disponible en GitHub leyendo version.txt.
 * Compatible con Java 8 y sin librerias externas.
 */
public final class UpdateChecker {
    public static final String REPO_URL = "https://github.com/DresMon12/AS400DataMigrator";

    private static final String[] REMOTE_VERSION_URLS = {
            "https://raw.githubusercontent.com/DresMon12/AS400DataMigrator/main/version.txt",
            "https://raw.githubusercontent.com/DresMon12/AS400DataMigrator/master/version.txt"
    };

    private static final String VERSION_FILE = "version.txt";
    private static final String FALLBACK_VERSION = "2.0.0";
    private static final int CONNECT_TIMEOUT_MS = 4000;
    private static final int READ_TIMEOUT_MS = 4000;
    private static final Pattern VERSION_PATTERN = Pattern.compile("^\\d{1,9}(?:\\.\\d{1,9}){0,3}$");

    private UpdateChecker() {
    }

    public static class UpdateInfo {
        private final String currentVersion;
        private final String latestVersion;
        private final boolean updateAvailable;
        private final String repoUrl;

        public UpdateInfo(String currentVersion, String latestVersion, boolean updateAvailable, String repoUrl) {
            this.currentVersion = currentVersion;
            this.latestVersion = latestVersion;
            this.updateAvailable = updateAvailable;
            this.repoUrl = repoUrl;
        }

        public String getCurrentVersion() {
            return currentVersion;
        }

        public String getLatestVersion() {
            return latestVersion;
        }

        public boolean isUpdateAvailable() {
            return updateAvailable;
        }

        public String getRepoUrl() {
            return repoUrl;
        }
    }

    /**
     * Lee la version local desde el JAR (/version.txt); si no existe (ejecucion desde IDE),
     * la busca en baseDir y como ultimo recurso devuelve FALLBACK_VERSION.
     */
    public static String getCurrentVersion(Path baseDir) {
        try (InputStream is = UpdateChecker.class.getResourceAsStream("/" + VERSION_FILE)) {
            if (is != null) {
                String parsed = readAndNormalizeVersion(is);
                if (parsed != null) {
                    return parsed;
                }
            }
        } catch (IOException ignored) {
            // Se intenta el respaldo en disco
        }

        if (baseDir != null) {
            Path localFile = baseDir.resolve(VERSION_FILE);
            if (Files.isRegularFile(localFile)) {
                try (InputStream is = Files.newInputStream(localFile)) {
                    String parsed = readAndNormalizeVersion(is);
                    if (parsed != null) {
                        return parsed;
                    }
                } catch (IOException ignored) {
                    // Se usa la version de respaldo
                }
            }
        }

        return FALLBACK_VERSION;
    }

    /**
     * Consulta version.txt en GitHub y compara contra currentVersion.
     */
    public static UpdateInfo checkForUpdates(String currentVersion) throws IOException {
        String normalizedCurrent = normalizeVersion(currentVersion);
        if (normalizedCurrent == null) {
            normalizedCurrent = FALLBACK_VERSION;
        }

        String remoteVersion = fetchRemoteVersion(normalizedCurrent);
        boolean newer = compareVersions(remoteVersion, normalizedCurrent) > 0;
        return new UpdateInfo(normalizedCurrent, remoteVersion, newer, REPO_URL);
    }

    private static String fetchRemoteVersion(String userAgentVersion) throws IOException {
        IOException lastError = null;
        long cacheBuster = System.currentTimeMillis();

        for (String baseUrl : REMOTE_VERSION_URLS) {
            HttpURLConnection conn = null;
            try {
                URL url = new URL(baseUrl + "?t=" + cacheBuster);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setUseCaches(false);
                conn.setInstanceFollowRedirects(true);
                conn.setRequestProperty("User-Agent", "AS400DataMigrator/" + userAgentVersion);
                conn.setRequestProperty("Cache-Control", "no-cache");

                int status = conn.getResponseCode();
                if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                    // Si la rama principal no es 'main', prueba automaticamente con 'master'
                    continue;
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IOException("HTTP " + status + " al consultar " + baseUrl);
                }

                try (InputStream is = conn.getInputStream()) {
                    String version = readAndNormalizeVersion(is);
                    if (version == null) {
                        throw new IOException("El version.txt remoto no contiene una version valida.");
                    }
                    return version;
                }
            } catch (IOException ex) {
                lastError = ex;
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
        }

        if (lastError != null) {
            throw lastError;
        }
        throw new IOException("No se encontro version.txt en el repositorio (ramas main/master).");
    }

    private static String readAndNormalizeVersion(InputStream is) throws IOException {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String clean = line.replace("\uFEFF", "").trim();
                if (!clean.isEmpty()) {
                    return normalizeVersion(clean);
                }
            }
            return null;
        }
    }

    private static String normalizeVersion(String raw) {
        if (raw == null) {
            return null;
        }
        String clean = raw.replace("\uFEFF", "").trim();
        if (clean.startsWith("v") || clean.startsWith("V")) {
            clean = clean.substring(1).trim();
        }
        if (clean.isEmpty() || !VERSION_PATTERN.matcher(clean).matches()) {
            return null;
        }
        return clean;
    }

    static int compareVersions(String a, String b) {
        String[] partsA = a.split("\\.");
        String[] partsB = b.split("\\.");
        int maxLen = Math.max(partsA.length, partsB.length);

        for (int i = 0; i < maxLen; i++) {
            int numA = i < partsA.length ? Integer.parseInt(partsA[i]) : 0;
            int numB = i < partsB.length ? Integer.parseInt(partsB[i]) : 0;
            if (numA != numB) {
                return Integer.compare(numA, numB);
            }
        }
        return 0;
    }
}
