package service;

import db.As400ConnectionFactory;
import model.MigrationOptions;
import model.MigrationStats;
import model.PreviewResult;
import model.ServerCredentials;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

public class DataMigrator {
    private static final int TYPE_TIMESTAMP_WITH_TIMEZONE = 2014;

    private static final Pattern ISO_DASH_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern ISO_SLASH_DATE = Pattern.compile("^\\d{4}/\\d{2}/\\d{2}$");
    private static final Pattern DMY_SLASH_4 = Pattern.compile("^\\d{2}/\\d{2}/\\d{4}$");
    private static final Pattern DMY_DASH_4 = Pattern.compile("^\\d{2}-\\d{2}-\\d{4}$");
    private static final Pattern DMY_SLASH_2 = Pattern.compile("^\\d{2}/\\d{2}/\\d{2}$");
    private static final Pattern DMY_DASH_2 = Pattern.compile("^\\d{2}-\\d{2}-\\d{2}$");
    private static final Pattern COMPACT_DATE_8 = Pattern.compile("^\\d{8}$");

    private static final DateTimeFormatter FMT_ISO_DASH = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_ISO_SLASH = DateTimeFormatter.ofPattern("uuuu/MM/dd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_DMY_SLASH_4 = DateTimeFormatter.ofPattern("dd/MM/uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_DMY_DASH_4 = DateTimeFormatter.ofPattern("dd-MM-uuuu")
            .withResolverStyle(ResolverStyle.STRICT);
    // Ventana 1940-2039 coherente con formatos de 2 digitos en IBM i (*DMY/*MDY/*YMD)
    private static final DateTimeFormatter FMT_DMY_SLASH_2 = new DateTimeFormatterBuilder()
            .appendPattern("dd/MM/")
            .appendValueReduced(ChronoField.YEAR, 2, 2, 1940)
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_DMY_DASH_2 = new DateTimeFormatterBuilder()
            .appendPattern("dd-MM-")
            .appendValueReduced(ChronoField.YEAR, 2, 2, 1940)
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_COMPACT_8 = DateTimeFormatter.ofPattern("uuuuMMdd")
            .withResolverStyle(ResolverStyle.STRICT);

    private static final DateTimeFormatter FMT_TIME_HMS = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_TIME_HM = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_TIME_IBMI = DateTimeFormatter.ofPattern("HH.mm.ss")
            .withResolverStyle(ResolverStyle.STRICT);

    private static final DateTimeFormatter FMT_TS_SPACE = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd HH:mm:ss")
            .optionalStart()
            .appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true)
            .optionalEnd()
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_TS_T = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd'T'HH:mm:ss")
            .optionalStart()
            .appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true)
            .optionalEnd()
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter FMT_TS_IBMI = new DateTimeFormatterBuilder()
            .appendPattern("uuuu-MM-dd-HH.mm.ss")
            .optionalStart()
            .appendFraction(ChronoField.NANO_OF_SECOND, 1, 9, true)
            .optionalEnd()
            .toFormatter(Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    public interface MigrationListener {
        void onLog(String level, String message);
        void onProgress(MigrationStats stats, int maxRows);
    }

    public PreviewResult preview(
            ServerCredentials source,
            String rawSql,
            int limit,
            String jt400Path,
            String extraJdbcParams,
            boolean trimStrings,
            Path baseDir) throws SQLException {
        return preview(source, rawSql, limit, jt400Path, extraJdbcParams, trimStrings, baseDir, null);
    }

    public PreviewResult preview(
            ServerCredentials source,
            String rawSql,
            int limit,
            String jt400Path,
            String extraJdbcParams,
            boolean trimStrings,
            Path baseDir,
            AtomicBoolean cancelFlag) throws SQLException {

        String selectSql = SqlValidator.normalizeAndValidateSelect(rawSql);
        if (limit < 0) {
            throw new IllegalArgumentException("El limite de filas preview no puede ser negativo (0 = todos).");
        }
        long started = System.currentTimeMillis();

        try (Connection conn = As400ConnectionFactory.connect(source, jt400Path, extraJdbcParams, baseDir, true);
             Statement stmt = conn.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {

            if (limit == 0) {
                stmt.setFetchSize(500);
            } else {
                int fetchSize = (limit == Integer.MAX_VALUE) ? 500 : Math.min(limit + 1, 500);
                stmt.setFetchSize(fetchSize);
                if (limit < Integer.MAX_VALUE) {
                    stmt.setMaxRows(limit + 1);
                }
            }

            try (ResultSet rs = stmt.executeQuery(selectSql)) {
                ResultSetMetaData meta = rs.getMetaData();
                int colCount = meta.getColumnCount();
                List<String> columns = new ArrayList<String>(colCount);
                List<String> colTypes = new ArrayList<String>(colCount);
                int[] sqlTypes = new int[colCount];

                for (int i = 1; i <= colCount; i++) {
                    String label = meta.getColumnLabel(i);
                    if (label == null || label.trim().isEmpty()) {
                        label = meta.getColumnName(i);
                    }
                    columns.add(label == null ? "COL" + i : label.trim());
                    String typeName = meta.getColumnTypeName(i);
                    colTypes.add(typeName == null ? "UNKNOWN" : typeName.trim());
                    sqlTypes[i - 1] = meta.getColumnType(i);
                }

                List<Object[]> rows = new ArrayList<Object[]>();
                boolean truncated = false;
                while (rs.next()) {
                    if (cancelFlag != null && cancelFlag.get()) {
                        truncated = true;
                        break;
                    }
                    if (limit > 0 && rows.size() >= limit) {
                        truncated = true;
                        break;
                    }
                    Object[] row = new Object[colCount];
                    for (int i = 1; i <= colCount; i++) {
                        Object val = readPreviewValue(rs, i, sqlTypes[i - 1], trimStrings);
                        row[i - 1] = val;
                    }
                    rows.add(row);
                }

                return new PreviewResult(columns, colTypes, rows, truncated, System.currentTimeMillis() - started);
            }
        }
    }

    public MigrationStats migrate(
            ServerCredentials source,
            ServerCredentials target,
            MigrationOptions options,
            Path baseDir,
            AtomicBoolean cancelFlag,
            MigrationListener listener) throws SQLException {

        String selectSql = SqlValidator.normalizeAndValidateSelect(options.getQuery());
        String targetTable = SqlValidator.validateTargetTable(options.getTargetTable());
        int batchSize = options.getBatchSize();
        int maxRows = options.getMaxRows();

        if (batchSize <= 0) {
            throw new IllegalArgumentException("El tamano de lote debe ser mayor que 0.");
        }
        if (maxRows < 0) {
            throw new IllegalArgumentException("El limite de registros no puede ser negativo (0 = todos).");
        }

        long started = System.currentTimeMillis();
        log(listener, "info", "Conectando a origen: " + source.getDisplayName() + "...");

        try (Connection sourceConn = As400ConnectionFactory.connect(
                source, options.getJt400Path(), options.getExtraJdbcParams(), baseDir, true);
             Statement selectStmt = sourceConn.createStatement(
                     ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {

            selectStmt.setFetchSize(batchSize);
            if (maxRows > 0) {
                selectStmt.setMaxRows(maxRows);
            }

            log(listener, "info", "Ejecutando consulta SELECT en origen...");
            try (ResultSet rs = selectStmt.executeQuery(selectSql)) {
                if (!rs.next()) {
                    MigrationStats empty = new MigrationStats(0L, 0L, 0L, System.currentTimeMillis() - started, false, 0L);
                    log(listener, "warn", "La consulta no devolvio registros. No se abrio conexion de escritura.");
                    progress(listener, empty, maxRows);
                    return empty;
                }

                ResultSetMetaData meta = rs.getMetaData();
                int colCount = meta.getColumnCount();
                if (colCount <= 0) {
                    throw new SQLException("La consulta no devolvio columnas.");
                }

                List<String> colLabels = new ArrayList<String>(colCount);
                String[] colRawNames = new String[colCount];
                String[] colTypeNames = new String[colCount];
                int[] colTypes = new int[colCount];
                for (int i = 1; i <= colCount; i++) {
                    String rawName = meta.getColumnName(i);
                    rawName = rawName == null ? "" : rawName.trim();
                    String label = meta.getColumnLabel(i);
                    if (label == null || label.trim().isEmpty()) {
                        label = rawName;
                    }
                    colLabels.add(label == null ? "" : label.trim());
                    colRawNames[i - 1] = rawName;
                    String typeName = meta.getColumnTypeName(i);
                    colTypeNames[i - 1] = typeName == null ? "UNKNOWN" : typeName.trim();
                    int sqlType = meta.getColumnType(i);
                    colTypes[i - 1] = (sqlType == Types.NULL) ? Types.VARCHAR : sqlType;
                }

                String insertSql = SqlValidator.buildInsertSql(targetTable, colLabels, options.isIncludeColumnNames());
                log(listener, "info", "Detectadas " + colCount + " columnas. Conectando a destino: " + target.getDisplayName() + "...");

                return streamRowsToTarget(
                        target,
                        rs,
                        colCount,
                        colLabels,
                        colRawNames,
                        colTypes,
                        colTypeNames,
                        insertSql,
                        options,
                        baseDir,
                        cancelFlag,
                        listener,
                        started
                );
            }
        }
    }

    private MigrationStats streamRowsToTarget(
            ServerCredentials target,
            ResultSet rs,
            int colCount,
            List<String> colLabels,
            String[] colRawNames,
            int[] colTypes,
            String[] colTypeNames,
            String insertSql,
            MigrationOptions options,
            Path baseDir,
            AtomicBoolean cancelFlag,
            MigrationListener listener,
            long started) throws SQLException {

        long rowsRead = 0L;
        long rowsInserted = 0L;
        long batches = 0L;
        long nullsReplaced = 0L;
        int pendingInBatch = 0;
        int batchSize = options.getBatchSize();
        int maxRows = options.getMaxRows();
        boolean useTx = options.isUseTransactions();
        boolean trimStrings = options.isTrimStrings();

        String[] matchedRuleValues = new String[colCount];
        String[] matchedRuleKeys = new String[colCount];
        Map<String, Long> nullsByColumn = new LinkedHashMap<String, Long>();

        if (options.isApplyNullDefaults() && !options.getNullDefaults().isEmpty()) {
            Map<String, String> rules = options.getNullDefaults();
            StringBuilder summary = new StringBuilder();
            int matchedCount = 0;
            for (int i = 0; i < colCount; i++) {
                String labelKey = colLabels.get(i).toUpperCase(Locale.ROOT);
                String rawKey = colRawNames[i].toUpperCase(Locale.ROOT);
                String matchedKey = null;
                if (!labelKey.isEmpty() && rules.containsKey(labelKey)) {
                    matchedKey = labelKey;
                } else if (!rawKey.isEmpty() && rules.containsKey(rawKey)) {
                    matchedKey = rawKey;
                }
                if (matchedKey != null) {
                    matchedRuleKeys[i] = matchedKey;
                    matchedRuleValues[i] = rules.get(matchedKey);
                    if (matchedCount > 0) {
                        summary.append(", ");
                    }
                    summary.append(colLabels.get(i).isEmpty() ? matchedKey : colLabels.get(i))
                            .append('=')
                            .append(formatValueForLog(matchedRuleValues[i]));
                    matchedCount++;
                }
            }
            if (matchedCount > 0) {
                log(listener, "info", "Reglas NULL activas en esta consulta (" + matchedCount + "): " + summary.toString());
            } else {
                log(listener, "info", "Ninguna regla de reemplazo NULL coincide con las columnas de esta consulta.");
            }
        } else if (!options.isApplyNullDefaults() && !options.getNullDefaults().isEmpty()) {
            log(listener, "info", "Reemplazo de NULL desactivado para esta ejecucion.");
        }

        try (Connection targetConn = As400ConnectionFactory.connect(
                target, options.getJt400Path(), options.getExtraJdbcParams(), baseDir, !useTx)) {

            try (PreparedStatement insertStmt = targetConn.prepareStatement(insertSql)) {
                do {
                    if (cancelFlag != null && cancelFlag.get()) {
                        rollbackQuietly(targetConn, useTx, null, listener);
                        MigrationStats cancelled = new MigrationStats(
                                rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, true, nullsReplaced
                        );
                        if (useTx) {
                            log(listener, "warn", "Migracion cancelada por el usuario.");
                        } else {
                            log(listener, "warn",
                                    "Migracion cancelada. Con autocommit activo, los lotes ya enviados permanecen en destino.");
                        }
                        return cancelled;
                    }

                    for (int i = 1; i <= colCount; i++) {
                        int idx = i - 1;
                        String colLabel = colLabels.get(idx).isEmpty() ? "COL" + i : colLabels.get(idx);
                        boolean replaced = bindColumn(
                                insertStmt,
                                rs,
                                i,
                                colTypes[idx],
                                colTypeNames[idx],
                                colLabel,
                                trimStrings,
                                matchedRuleValues[idx]
                        );
                        if (replaced) {
                            nullsReplaced++;
                            String statKey = matchedRuleKeys[idx] != null ? matchedRuleKeys[idx] : colLabel;
                            Long prev = nullsByColumn.get(statKey);
                            nullsByColumn.put(statKey, prev == null ? 1L : prev + 1L);
                        }
                    }
                    insertStmt.addBatch();
                    rowsRead++;
                    pendingInBatch++;

                    if (pendingInBatch == batchSize) {
                        rowsInserted += executeBatchAndCount(insertStmt);
                        batches++;
                        pendingInBatch = 0;
                        progress(listener, new MigrationStats(
                                rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, false, nullsReplaced
                        ), maxRows);
                    }
                } while ((maxRows == 0 || rowsRead < maxRows) && rs.next());

                if (cancelFlag != null && cancelFlag.get()) {
                    rollbackQuietly(targetConn, useTx, null, listener);
                    MigrationStats cancelled = new MigrationStats(
                            rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, true, nullsReplaced
                    );
                    log(listener, "warn", useTx
                            ? "Migracion cancelada antes de confirmar el ultimo lote."
                            : "Migracion cancelada antes del ultimo lote.");
                    return cancelled;
                }

                // Vacia siempre el ultimo lote incompleto
                if (pendingInBatch > 0) {
                    rowsInserted += executeBatchAndCount(insertStmt);
                    batches++;
                    progress(listener, new MigrationStats(
                            rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, false, nullsReplaced
                    ), maxRows);
                }

                if (useTx) {
                    targetConn.commit();
                    log(listener, "info", "Transaccion confirmada (COMMIT) en destino.");
                }
            } catch (SQLException ex) {
                rollbackQuietly(targetConn, useTx, ex, listener);
                throw ex;
            } catch (RuntimeException ex) {
                rollbackQuietly(targetConn, useTx, ex, listener);
                throw ex;
            }
        }

        if (nullsReplaced > 0L) {
            StringBuilder detail = new StringBuilder();
            for (Map.Entry<String, Long> entry : nullsByColumn.entrySet()) {
                if (detail.length() > 0) {
                    detail.append(", ");
                }
                detail.append(entry.getKey()).append(": ").append(String.format("%,d", entry.getValue()));
            }
            log(listener, "info", String.format(
                    "Reemplazos NULL aplicados: %,d valores (%s).",
                    nullsReplaced,
                    detail.toString()
            ));
        }

        MigrationStats finalStats = new MigrationStats(
                rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, false, nullsReplaced
        );
        log(listener, "ok", String.format(
                "Migracion completada: %,d registros en %,d lotes (%.2f s, %,.1f filas/s).",
                finalStats.getRowsInserted(),
                finalStats.getBatchesExecuted(),
                finalStats.getElapsedMillis() / 1000.0,
                finalStats.getRowsPerSecond()
        ));
        return finalStats;
    }

    private Object readPreviewValue(ResultSet rs, int index, int sqlType, boolean trimStrings) throws SQLException {
        if (sqlType == Types.BLOB || sqlType == Types.BINARY || sqlType == Types.VARBINARY || sqlType == Types.LONGVARBINARY) {
            byte[] bytes = rs.getBytes(index);
            if (bytes == null) {
                return null;
            }
            return "<BINARY " + bytes.length + " bytes>";
        }
        Object value = rs.getObject(index);
        if (value == null || rs.wasNull()) {
            return null;
        }
        if (trimStrings && value instanceof String && (sqlType == Types.CHAR || sqlType == Types.NCHAR)) {
            return ((String) value).trim();
        }
        return value;
    }

    private boolean bindColumn(
            PreparedStatement stmt,
            ResultSet rs,
            int index,
            int sqlType,
            String sqlTypeName,
            String colLabel,
            boolean trimStrings,
            String nullDefaultValue) throws SQLException {

        switch (sqlType) {
            case Types.BLOB:
            case Types.BINARY:
            case Types.VARBINARY:
            case Types.LONGVARBINARY: {
                byte[] bytes = rs.getBytes(index);
                if (bytes == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setBytes(index, bytes);
                }
                return false;
            }
            case Types.CHAR:
            case Types.NCHAR:
            case Types.VARCHAR:
            case Types.NVARCHAR:
            case Types.LONGVARCHAR:
            case Types.LONGNVARCHAR:
            case Types.CLOB:
            case Types.NCLOB: {
                String text = rs.getString(index);
                if (text == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    if (trimStrings && (sqlType == Types.CHAR || sqlType == Types.NCHAR)) {
                        text = rtrim(text);
                    }
                    stmt.setString(index, text);
                }
                return false;
            }
            case Types.DECIMAL:
            case Types.NUMERIC: {
                BigDecimal dec = rs.getBigDecimal(index);
                if (dec == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setBigDecimal(index, dec);
                }
                return false;
            }
            case Types.DATE: {
                Date date = rs.getDate(index);
                if (date == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setDate(index, date);
                }
                return false;
            }
            case Types.TIME: {
                Time time = rs.getTime(index);
                if (time == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setTime(index, time);
                }
                return false;
            }
            case Types.TIMESTAMP:
            case TYPE_TIMESTAMP_WITH_TIMEZONE: {
                Timestamp ts = rs.getTimestamp(index);
                if (ts == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setTimestamp(index, ts);
                }
                return false;
            }
            default: {
                Object val = rs.getObject(index);
                if (val == null || rs.wasNull()) {
                    if (nullDefaultValue != null) {
                        bindNullDefault(stmt, index, sqlType, sqlTypeName, colLabel, nullDefaultValue);
                        return true;
                    }
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setObject(index, val);
                }
                return false;
            }
        }
    }

    private void bindNullDefault(
            PreparedStatement stmt,
            int index,
            int sqlType,
            String sqlTypeName,
            String colLabel,
            String rawValue) throws SQLException {

        switch (sqlType) {
            case Types.BLOB:
            case Types.BINARY:
            case Types.VARBINARY:
            case Types.LONGVARBINARY: {
                if (rawValue.isEmpty()) {
                    stmt.setBytes(index, new byte[0]);
                    return;
                }
                String lower = rawValue.trim().toLowerCase(Locale.ROOT);
                if (lower.startsWith("hex:") || lower.startsWith("0x")) {
                    String hex = lower.startsWith("hex:") ? lower.substring(4).trim() : lower.substring(2).trim();
                    stmt.setBytes(index, parseHexBytes(hex, colLabel, sqlTypeName));
                    return;
                }
                throw new SQLException(
                        "Valor de reemplazo NULL invalido para columna binaria '" + colLabel + "' (" + sqlTypeName
                                + "): '" + rawValue + "'. Usa vacio o prefijo hex:/0x (ej. 0x00)."
                );
            }
            case Types.CHAR:
            case Types.NCHAR:
            case Types.VARCHAR:
            case Types.NVARCHAR:
            case Types.LONGVARCHAR:
            case Types.LONGNVARCHAR:
            case Types.CLOB:
            case Types.NCLOB: {
                stmt.setString(index, rawValue);
                return;
            }
            case Types.DECIMAL:
            case Types.NUMERIC: {
                String trimmed = rawValue.trim();
                try {
                    stmt.setBigDecimal(index, new BigDecimal(trimmed));
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "numero decimal (ej. 0 o 0.00)", ex);
                }
                return;
            }
            case Types.TINYINT: {
                String trimmed = rawValue.trim();
                try {
                    stmt.setByte(index, Byte.parseByte(trimmed));
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "entero entre -128 y 127", ex);
                }
                return;
            }
            case Types.SMALLINT: {
                String trimmed = rawValue.trim();
                try {
                    stmt.setShort(index, Short.parseShort(trimmed));
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "entero SMALLINT (ej. 0)", ex);
                }
                return;
            }
            case Types.INTEGER: {
                String trimmed = rawValue.trim();
                try {
                    stmt.setInt(index, Integer.parseInt(trimmed));
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "entero INTEGER (ej. 0)", ex);
                }
                return;
            }
            case Types.BIGINT: {
                String trimmed = rawValue.trim();
                try {
                    stmt.setLong(index, Long.parseLong(trimmed));
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "entero BIGINT (ej. 0)", ex);
                }
                return;
            }
            case Types.REAL: {
                String trimmed = rawValue.trim();
                try {
                    float f = Float.parseFloat(trimmed);
                    if (Float.isNaN(f) || Float.isInfinite(f)) {
                        throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "numero REAL finito (ej. 0)", null);
                    }
                    stmt.setFloat(index, f);
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "numero REAL (ej. 0.0)", ex);
                }
                return;
            }
            case Types.FLOAT:
            case Types.DOUBLE: {
                String trimmed = rawValue.trim();
                try {
                    double d = Double.parseDouble(trimmed);
                    if (Double.isNaN(d) || Double.isInfinite(d)) {
                        throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "numero DOUBLE finito (ej. 0)", null);
                    }
                    stmt.setDouble(index, d);
                } catch (NumberFormatException ex) {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "numero decimal (ej. 0.0)", ex);
                }
                return;
            }
            case Types.BOOLEAN:
            case Types.BIT: {
                String normalized = rawValue.trim().toLowerCase(Locale.ROOT);
                if ("true".equals(normalized) || "si".equals(normalized) || "s".equals(normalized) || "1".equals(normalized)) {
                    stmt.setBoolean(index, true);
                } else if ("false".equals(normalized) || "no".equals(normalized) || "n".equals(normalized) || "0".equals(normalized)) {
                    stmt.setBoolean(index, false);
                } else {
                    throw invalidDefaultException(colLabel, sqlTypeName, rawValue, "true/false/1/0", null);
                }
                return;
            }
            case Types.DATE: {
                stmt.setDate(index, parseSqlDate(rawValue, colLabel, sqlTypeName));
                return;
            }
            case Types.TIME: {
                stmt.setTime(index, parseSqlTime(rawValue, colLabel, sqlTypeName));
                return;
            }
            case Types.TIMESTAMP:
            case TYPE_TIMESTAMP_WITH_TIMEZONE: {
                stmt.setTimestamp(index, parseSqlTimestamp(rawValue, colLabel, sqlTypeName));
                return;
            }
            default: {
                stmt.setString(index, rawValue);
            }
        }
    }

    static Date parseSqlDate(String rawValue, String colLabel, String sqlTypeName) throws SQLException {
        LocalDate ld = parseLocalDate(rawValue, colLabel, sqlTypeName);
        return Date.valueOf(ld);
    }

    private static LocalDate parseLocalDate(String rawValue, String colLabel, String sqlTypeName) throws SQLException {
        String trimmed = rawValue.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if ("CURRENT_DATE".equals(upper) || "TODAY".equals(upper) || "HOY".equals(upper)) {
            return LocalDate.now();
        }
        try {
            if (ISO_DASH_DATE.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_ISO_DASH);
            }
            if (ISO_SLASH_DATE.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_ISO_SLASH);
            }
            if (DMY_SLASH_4.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_DMY_SLASH_4);
            }
            if (DMY_DASH_4.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_DMY_DASH_4);
            }
            if (DMY_SLASH_2.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_DMY_SLASH_2);
            }
            if (DMY_DASH_2.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_DMY_DASH_2);
            }
            if (COMPACT_DATE_8.matcher(trimmed).matches()) {
                return LocalDate.parse(trimmed, FMT_COMPACT_8);
            }
        } catch (DateTimeParseException ex) {
            throw invalidDefaultException(
                    colLabel, sqlTypeName, rawValue,
                    "fecha valida (YYYY-MM-DD, DD/MM/YYYY, DD/MM/YY, YYYYMMDD o CURRENT_DATE)", ex
            );
        }
        throw invalidDefaultException(
                colLabel, sqlTypeName, rawValue,
                "fecha valida (YYYY-MM-DD, DD/MM/YYYY, DD/MM/YY, YYYYMMDD o CURRENT_DATE)", null
        );
    }

    static Time parseSqlTime(String rawValue, String colLabel, String sqlTypeName) throws SQLException {
        String trimmed = rawValue.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if ("CURRENT_TIME".equals(upper) || "NOW".equals(upper) || "AHORA".equals(upper)) {
            return Time.valueOf(LocalTime.now().withNano(0));
        }
        try {
            if (trimmed.length() == 8 && trimmed.charAt(2) == ':' && trimmed.charAt(5) == ':') {
                return Time.valueOf(LocalTime.parse(trimmed, FMT_TIME_HMS));
            }
            if (trimmed.length() == 5 && trimmed.charAt(2) == ':') {
                return Time.valueOf(LocalTime.parse(trimmed, FMT_TIME_HM));
            }
            if (trimmed.length() == 8 && trimmed.charAt(2) == '.' && trimmed.charAt(5) == '.') {
                return Time.valueOf(LocalTime.parse(trimmed, FMT_TIME_IBMI));
            }
        } catch (DateTimeParseException ex) {
            throw invalidDefaultException(
                    colLabel, sqlTypeName, rawValue,
                    "hora valida (HH:mm:ss, HH:mm, HH.mm.ss o CURRENT_TIME)", ex
            );
        }
        throw invalidDefaultException(
                colLabel, sqlTypeName, rawValue,
                "hora valida (HH:mm:ss, HH:mm, HH.mm.ss o CURRENT_TIME)", null
        );
    }

    static Timestamp parseSqlTimestamp(String rawValue, String colLabel, String sqlTypeName) throws SQLException {
        String trimmed = rawValue.trim();
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if ("CURRENT_TIMESTAMP".equals(upper) || "NOW".equals(upper) || "AHORA".equals(upper)) {
            return Timestamp.valueOf(LocalDateTime.now());
        }
        try {
            if (trimmed.contains("T")) {
                return Timestamp.valueOf(LocalDateTime.parse(trimmed, FMT_TS_T));
            }
            if (trimmed.contains(" ")) {
                return Timestamp.valueOf(LocalDateTime.parse(trimmed, FMT_TS_SPACE));
            }
            if (trimmed.length() >= 19 && trimmed.charAt(10) == '-' && trimmed.charAt(13) == '.') {
                return Timestamp.valueOf(LocalDateTime.parse(trimmed, FMT_TS_IBMI));
            }
            // Permite indicar solo fecha para un TIMESTAMP (asume 00:00:00)
            LocalDate dateOnly = parseLocalDate(trimmed, colLabel, sqlTypeName);
            return Timestamp.valueOf(dateOnly.atStartOfDay());
        } catch (DateTimeParseException ex) {
            throw invalidDefaultException(
                    colLabel, sqlTypeName, rawValue,
                    "timestamp valido (YYYY-MM-DD HH:mm:ss, YYYY-MM-DD-HH.mm.ss.SSSSSS o CURRENT_TIMESTAMP)", ex
            );
        } catch (SQLException ex) {
            throw invalidDefaultException(
                    colLabel, sqlTypeName, rawValue,
                    "timestamp valido (YYYY-MM-DD HH:mm:ss, YYYY-MM-DD-HH.mm.ss.SSSSSS o CURRENT_TIMESTAMP)", ex
            );
        }
    }

    private static byte[] parseHexBytes(String hex, String colLabel, String sqlTypeName) throws SQLException {
        if (hex.isEmpty()) {
            return new byte[0];
        }
        if ((hex.length() % 2) != 0) {
            throw invalidDefaultException(colLabel, sqlTypeName, hex, "hexadecimal con longitud par (ej. 0x00FF)", null);
        }
        byte[] data = new byte[hex.length() / 2];
        for (int i = 0; i < hex.length(); i += 2) {
            int hi = Character.digit(hex.charAt(i), 16);
            int lo = Character.digit(hex.charAt(i + 1), 16);
            if (hi < 0 || lo < 0) {
                throw invalidDefaultException(colLabel, sqlTypeName, hex, "hexadecimal valido (ej. 0x00FF)", null);
            }
            data[i / 2] = (byte) ((hi << 4) + lo);
        }
        return data;
    }

    private static SQLException invalidDefaultException(
            String colLabel, String sqlTypeName, String rawValue, String expected, Throwable cause) {
        String msg = "Valor de reemplazo NULL invalido para la columna '" + colLabel + "' (" + sqlTypeName
                + "): '" + rawValue + "'. Se esperaba: " + expected + ".";
        return cause == null ? new SQLException(msg) : new SQLException(msg, cause);
    }

    public static String formatValueForLog(String value) {
        if (value == null || value.isEmpty()) {
            return "<VACIO>";
        }
        boolean onlySpaces = true;
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) != ' ') {
                onlySpaces = false;
                break;
            }
        }
        if (onlySpaces) {
            return "<ESPACIO x" + value.length() + ">";
        }
        return "'" + value + "'";
    }

    private String rtrim(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) <= ' ') {
            end--;
        }
        return end == value.length() ? value : value.substring(0, end);
    }

    private long executeBatchAndCount(PreparedStatement stmt) throws SQLException {
        int[] results = stmt.executeBatch();
        stmt.clearBatch();
        long inserted = 0L;
        for (int count : results) {
            if (count >= 0) {
                inserted += count;
            } else if (count == Statement.SUCCESS_NO_INFO) {
                inserted += 1L;
            } else if (count == Statement.EXECUTE_FAILED) {
                throw new SQLException("Una de las sentencias del lote fallo (EXECUTE_FAILED).");
            }
        }
        return inserted;
    }

    private void rollbackQuietly(
            Connection conn,
            boolean useTx,
            Throwable primaryError,
            MigrationListener listener) {
        if (!useTx || conn == null) {
            return;
        }
        try {
            conn.rollback();
            log(listener, "warn", "Se ejecuto ROLLBACK en el servidor destino.");
        } catch (SQLException rollbackEx) {
            if (primaryError != null) {
                primaryError.addSuppressed(rollbackEx);
            }
            log(listener, "error", "No se pudo completar el ROLLBACK: " + rollbackEx.getMessage());
        }
    }

    public static String getDiagnosticHint(SQLException e) {
        int code = e.getErrorCode();
        if (code == -7008) {
            return "Pista IBM i (SQL7008): el archivo destino no tiene journaling activo. "
                    + "Desmarca 'Transacciones atomicas' o habilita el journal en la tabla.";
        }
        if (code == -204) {
            return "Pista IBM i (SQL0204): el objeto o tabla indicada no existe en esa libreria.";
        }
        if (code == -407) {
            return "Pista IBM i (SQL0407): se intento insertar NULL en una columna NOT NULL en destino. "
                    + "Configura un valor por defecto en 'Configurar reglas NULL...' (o en servers.properties con "
                    + "migration.null.default.COLUMNA=VALOR) y activa 'Reemplazar NULL por defecto'.";
        }
        if (code == -803) {
            return "Pista IBM i (SQL0803): clave duplicada detectada en la tabla destino.";
        }
        if (code == -117) {
            return "Pista IBM i (SQL0117): la cantidad de columnas del SELECT no coincide con la tabla destino. "
                    + "Prueba activar 'Incluir nombres de columna en INSERT'.";
        }
        return null;
    }

    private void log(MigrationListener listener, String level, String message) {
        if (listener != null) {
            listener.onLog(level, message);
        }
    }

    private void progress(MigrationListener listener, MigrationStats stats, int maxRows) {
        if (listener != null) {
            listener.onProgress(stats, maxRows);
        }
    }
}
