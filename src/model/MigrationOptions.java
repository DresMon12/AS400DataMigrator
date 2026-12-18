package model;

public class MigrationOptions {
    private final String query;
    private final String targetTable;
    private final int batchSize;
    private final int maxRows;
    private final boolean useTransactions;
    private final boolean includeColumnNames;
    private final boolean trimStrings;
    private final String jt400Path;
    private final String extraJdbcParams;

    public MigrationOptions(
            String query,
            String targetTable,
            int batchSize,
            int maxRows,
            boolean useTransactions,
            boolean includeColumnNames,
            boolean trimStrings,
            String jt400Path,
            String extraJdbcParams) {
        this.query = query;
        this.targetTable = targetTable;
        this.batchSize = batchSize;
        this.maxRows = maxRows;
        this.useTransactions = useTransactions;
        this.includeColumnNames = includeColumnNames;
        this.trimStrings = trimStrings;
        this.jt400Path = jt400Path == null ? "" : jt400Path.trim();
        this.extraJdbcParams = extraJdbcParams == null ? "" : extraJdbcParams.trim();
    }

    public String getQuery() {
        return query;
    }

    public String getTargetTable() {
        return targetTable;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public int getMaxRows() {
        return maxRows;
    }

    public boolean isUseTransactions() {
        return useTransactions;
    }

    public boolean isIncludeColumnNames() {
        return includeColumnNames;
    }

    public boolean isTrimStrings() {
        return trimStrings;
    }

    public String getJt400Path() {
        return jt400Path;
    }

    public String getExtraJdbcParams() {
        return extraJdbcParams;
    }
}
