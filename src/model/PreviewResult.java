package model;

import java.util.Collections;
import java.util.List;

public class PreviewResult {
    private final List<String> columns;
    private final List<String> columnTypes;
    private final List<Object[]> rows;
    private final boolean truncated;
    private final long elapsedMillis;

    public PreviewResult(
            List<String> columns,
            List<String> columnTypes,
            List<Object[]> rows,
            boolean truncated,
            long elapsedMillis) {
        this.columns = Collections.unmodifiableList(columns);
        this.columnTypes = Collections.unmodifiableList(columnTypes);
        this.rows = Collections.unmodifiableList(rows);
        this.truncated = truncated;
        this.elapsedMillis = elapsedMillis;
    }

    public List<String> getColumns() {
        return columns;
    }

    public List<String> getColumnTypes() {
        return columnTypes;
    }

    public List<Object[]> getRows() {
        return rows;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public long getElapsedMillis() {
        return elapsedMillis;
    }
}
