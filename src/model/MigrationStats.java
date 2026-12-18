package model;

public class MigrationStats {
    private final long rowsRead;
    private final long rowsInserted;
    private final long batchesExecuted;
    private final long elapsedMillis;
    private final boolean cancelled;

    public MigrationStats(long rowsRead, long rowsInserted, long batchesExecuted, long elapsedMillis, boolean cancelled) {
        this.rowsRead = rowsRead;
        this.rowsInserted = rowsInserted;
        this.batchesExecuted = batchesExecuted;
        this.elapsedMillis = elapsedMillis;
        this.cancelled = cancelled;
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

    public double getRowsPerSecond() {
        if (elapsedMillis <= 0L) {
            return 0.0;
        }
        return (rowsInserted * 1000.0) / elapsedMillis;
    }
}
