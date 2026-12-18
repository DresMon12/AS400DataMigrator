package model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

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
    private final boolean applyNullDefaults;
    private final Map<String, String> nullDefaults;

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
        this(
                query,
                targetTable,
                batchSize,
                maxRows,
                useTransactions,
                includeColumnNames,
                trimStrings,
                jt400Path,
                extraJdbcParams,
                false,
                Collections.<String, String>emptyMap()
        );
    }

    public MigrationOptions(
            String query,
            String targetTable,
            int batchSize,
            int maxRows,
            boolean useTransactions,
            boolean includeColumnNames,
            boolean trimStrings,
            String jt400Path,
            String extraJdbcParams,
            boolean applyNullDefaults,
            Map<String, String> nullDefaults) {
        this.query = query;
        this.targetTable = targetTable;
        this.batchSize = batchSize;
        this.maxRows = maxRows;
        this.useTransactions = useTransactions;
        this.includeColumnNames = includeColumnNames;
        this.trimStrings = trimStrings;
        this.jt400Path = jt400Path == null ? "" : jt400Path.trim();
        this.extraJdbcParams = extraJdbcParams == null ? "" : extraJdbcParams.trim();
        this.applyNullDefaults = applyNullDefaults;

        Map<String, String> normalized = new LinkedHashMap<String, String>();
        if (nullDefaults != null) {
            for (Map.Entry<String, String> entry : nullDefaults.entrySet()) {
                String col = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
                if (!col.isEmpty()) {
                    normalized.put(col, entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }
        this.nullDefaults = Collections.unmodifiableMap(normalized);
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

    public boolean isApplyNullDefaults() {
        return applyNullDefaults;
    }

    public Map<String, String> getNullDefaults() {
        return nullDefaults;
    }
}
