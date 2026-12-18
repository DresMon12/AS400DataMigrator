package model;

public class MigrationStats {
    private final long rowsRead;
    private final long rowsInserted;
    private final long batchesExecuted;
    private final long elapsedMillis;
    private final boolean cancelled;
    private final long nullsReplaced;

    public MigrationStats(long rowsRead, long rowsInserted, long batchesExecuted, long elapsedMillis, boolean cancelled) {
        this(rowsRead, rowsInserted, batchesExecuted, elapsedMillis, cancelled, 0L);
    }

    public MigrationStats(
            long rowsRead,
            long rowsInserted,
            long batchesExecuted,
            long elapsedMillis,
            boolean cancelled,
            long nullsReplaced) {
        this.rowsRead = rowsRead;
        this.rowsInserted = rowsInserted;
        this.batchesExecuted = batchesExecuted;
        this.elapsedMillis = elapsedMillis;
        this.cancelled = cancelled;
        this.nullsReplaced = nullsReplaced;
    }

    public long getRowsRead() {
        return rowsRead;
    }

    public long getRowsInserted() {
        return rowsInserted;
    }

    public long getBatchesExecuted() {
        return batchesExecuted;
    }

    public long getElapsedMillis() {
        return elapsedMillis;
    }

    public boolean isCancelled() {
        return cancelled;
    }

    public long getNullsReplaced() {
        return nullsReplaced;
    }

    public double getRowsPerSecond() {
        if (elapsedMillis <= 0L) {
            return 0.0;
        }
        return (rowsInserted * 1000.0) / elapsedMillis;
    }
}
