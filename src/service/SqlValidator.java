package service;

import java.util.List;
import java.util.regex.Pattern;

public final class SqlValidator {
    private static final Pattern HOST_PATTERN = Pattern.compile("^[A-Za-z0-9._:-]+$");
    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("^[A-Za-z_@#$][A-Za-z0-9_@#$]*$");
    private static final Pattern TABLE_NAME_PATTERN = Pattern.compile(
            "^[A-Za-z_@#$][A-Za-z0-9_@#$]*\\.[A-Za-z_@#$][A-Za-z0-9_@#$]*$"
    );
    private static final Pattern READ_ONLY_PREFIX = Pattern.compile("^(SELECT|WITH)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_COMMENTS = Pattern.compile(
            "^\\s*(?:--[^\\n]*\\n|/\\*.*?\\*/\\s*)+",
            Pattern.DOTALL
    );

    private SqlValidator() {
    }

    public static String validateHost(String rawHost) {
        String cleaned = rawHost == null ? "" : rawHost.trim();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("El host o IP del servidor es obligatorio.");
        }
        if (!HOST_PATTERN.matcher(cleaned).matches()) {
            throw new IllegalArgumentException(
                    "Host/IP invalido. No incluyas espacios, punto y coma ni caracteres especiales."
            );
        }
        return cleaned;
    }

    public static String validateTargetTable(String rawTable) {
        String cleaned = rawTable == null ? "" : rawTable.trim();
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("La tabla destino (LIBRERIA.ARCHIVO) es obligatoria.");
        }
        if (!TABLE_NAME_PATTERN.matcher(cleaned).matches()) {
            throw new IllegalArgumentException(
                    "Formato invalido de tabla destino. Usa 'LIBRERIA.ARCHIVO' sin espacios ni caracteres extra."
            );
        }
        return cleaned;
    }

    public static String normalizeAndValidateSelect(String rawSql) {
        if (rawSql == null) {
            throw new IllegalArgumentException("La consulta SQL es obligatoria.");
        }
        String cleaned = rawSql.trim();
        while (cleaned.endsWith(";")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("La consulta SQL es obligatoria.");
        }
        String withoutComments = LEADING_COMMENTS.matcher(cleaned).replaceFirst("").trim();
        if (!READ_ONLY_PREFIX.matcher(withoutComments).find()) {
            throw new IllegalArgumentException("Solo se permiten consultas de lectura que inicien con SELECT o WITH.");
        }
        return cleaned;
    }

    public static int parseIntInRange(String raw, String fieldName, int min, int max) {
        String cleaned = raw == null ? "" : raw.trim();
        int value;
        try {
            value = Integer.parseInt(cleaned);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(fieldName + " debe ser un numero entero.");
        }
        if (value < min || value > max) {
            throw new IllegalArgumentException(fieldName + " debe estar entre " + min + " y " + max + ".");
        }
        return value;
    }

    public static String buildInsertSql(String validatedTable, List<String> columnNames, boolean includeColumnNames) {
        if (columnNames == null || columnNames.isEmpty()) {
            throw new IllegalArgumentException("La consulta no devolvio columnas para insertar.");
        }

        StringBuilder sb = new StringBuilder(64 + columnNames.size() * 8);
        sb.append("INSERT INTO ").append(validatedTable);

        if (includeColumnNames) {
            sb.append(" (");
            for (int i = 0; i < columnNames.size(); i++) {
                String col = columnNames.get(i) == null ? "" : columnNames.get(i).trim();
                if (!IDENTIFIER_PATTERN.matcher(col).matches()) {
                    throw new IllegalArgumentException(
                            "El nombre de columna '" + col + "' no es un identificador valido para INSERT explicito. "
                                    + "Agrega un alias con 'AS NOMBRE' en tu SELECT o desmarca 'Incluir nombres de columna'."
                    );
                }
                if (i > 0) {
                    sb.append(", ");
                }
                sb.append(col);
            }
            sb.append(')');
        }

        sb.append(" VALUES (");
        for (int i = 0; i < columnNames.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append('?');
        }
        sb.append(')');
        return sb.toString();
    }
}
