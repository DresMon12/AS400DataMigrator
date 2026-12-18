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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class DataMigrator {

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
                    MigrationStats empty = new MigrationStats(0L, 0L, 0L, System.currentTimeMillis() - started, false);
                    log(listener, "warn", "La consulta no devolvio registros. No se abrio conexion de escritura.");
                    progress(listener, empty, maxRows);
                    return empty;
                }

                ResultSetMetaData meta = rs.getMetaData();
                int colCount = meta.getColumnCount();
                if (colCount <= 0) {
                    throw new SQLException("La consulta no devolvio columnas.");
                }

                List<String> colNames = new ArrayList<String>(colCount);
                int[] colTypes = new int[colCount];
                for (int i = 1; i <= colCount; i++) {
                    String label = meta.getColumnLabel(i);
                    if (label == null || label.trim().isEmpty()) {
                        label = meta.getColumnName(i);
                    }
                    colNames.add(label == null ? "" : label.trim());
                    int sqlType = meta.getColumnType(i);
                    colTypes[i - 1] = (sqlType == Types.NULL) ? Types.VARCHAR : sqlType;
                }

                String insertSql = SqlValidator.buildInsertSql(targetTable, colNames, options.isIncludeColumnNames());
                log(listener, "info", "Detectadas " + colCount + " columnas. Conectando a destino: " + target.getDisplayName() + "...");

                return streamRowsToTarget(
                        target,
                        rs,
                        colCount,
                        colTypes,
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
            int[] colTypes,
            String insertSql,
            MigrationOptions options,
            Path baseDir,
            AtomicBoolean cancelFlag,
            MigrationListener listener,
            long started) throws SQLException {

        long rowsRead = 0L;
        long rowsInserted = 0L;
        long batches = 0L;
        int pendingInBatch = 0;
        int batchSize = options.getBatchSize();
        int maxRows = options.getMaxRows();
        boolean useTx = options.isUseTransactions();
        boolean trimStrings = options.isTrimStrings();

        try (Connection targetConn = As400ConnectionFactory.connect(
                target, options.getJt400Path(), options.getExtraJdbcParams(), baseDir, !useTx)) {

            try (PreparedStatement insertStmt = targetConn.prepareStatement(insertSql)) {
                do {
                    if (cancelFlag != null && cancelFlag.get()) {
                        rollbackQuietly(targetConn, useTx, null, listener);
                        MigrationStats cancelled = new MigrationStats(
                                rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, true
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
                        bindColumn(insertStmt, rs, i, colTypes[i - 1], trimStrings);
                    }
                    insertStmt.addBatch();
                    rowsRead++;
                    pendingInBatch++;

                    if (pendingInBatch == batchSize) {
                        rowsInserted += executeBatchAndCount(insertStmt);
                        batches++;
                        pendingInBatch = 0;
                        progress(listener, new MigrationStats(
                                rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, false
                        ), maxRows);
                    }
                } while ((maxRows == 0 || rowsRead < maxRows) && rs.next());

                if (cancelFlag != null && cancelFlag.get()) {
                    rollbackQuietly(targetConn, useTx, null, listener);
                    MigrationStats cancelled = new MigrationStats(
                            rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, true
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
                            rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, false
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

        MigrationStats finalStats = new MigrationStats(
                rowsRead, rowsInserted, batches, System.currentTimeMillis() - started, false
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

    private void bindColumn(
            PreparedStatement stmt,
            ResultSet rs,
            int index,
            int sqlType,
            boolean trimStrings) throws SQLException {

        switch (sqlType) {
            case Types.BLOB:
            case Types.BINARY:
            case Types.VARBINARY:
            case Types.LONGVARBINARY: {
                byte[] bytes = rs.getBytes(index);
                if (bytes == null) {
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setBytes(index, bytes);
                }
                return;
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
                if (text == null) {
                    stmt.setNull(index, sqlType);
                } else {
                    if (trimStrings && (sqlType == Types.CHAR || sqlType == Types.NCHAR)) {
                        text = rtrim(text);
                    }
                    stmt.setString(index, text);
                }
                return;
            }
            case Types.DECIMAL:
            case Types.NUMERIC: {
                BigDecimal dec = rs.getBigDecimal(index);
                if (dec == null) {
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setBigDecimal(index, dec);
                }
                return;
            }
            case Types.DATE: {
                Date date = rs.getDate(index);
                if (date == null) {
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setDate(index, date);
                }
                return;
            }
            case Types.TIME: {
                Time time = rs.getTime(index);
                if (time == null) {
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setTime(index, time);
                }
                return;
            }
            case Types.TIMESTAMP: {
                Timestamp ts = rs.getTimestamp(index);
                if (ts == null) {
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setTimestamp(index, ts);
                }
                return;
            }
            default: {
                Object val = rs.getObject(index);
                if (val == null || rs.wasNull()) {
                    stmt.setNull(index, sqlType);
                } else {
                    stmt.setObject(index, val);
                }
            }
        }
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
