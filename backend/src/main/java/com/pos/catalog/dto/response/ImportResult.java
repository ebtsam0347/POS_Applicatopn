package com.pos.catalog.dto.response;

import java.util.List;

/** What an import did (or, on a dry run, would do). */
public record ImportResult(boolean dryRun, int rowsRead, int productsCreated, int productsUpdated,
        int variantsCreated, int variantsUpdated, int pricesChanged, List<RowError> errors) {

    public record RowError(int row, String message) {}
}
