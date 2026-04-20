package com.rag.system.service.retrieval;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable filter applied to vector search queries.
 * Null fields are ignored (i.e., no filter on that dimension).
 *
 * Usage:
 *   MetadataFilter.none()                              // no filter
 *   new MetadataFilter(docId, null, null, null)        // filter by document ID
 *   new MetadataFilter(null, "legal", from, to)        // filter by dept + date range
 */
public record MetadataFilter(
        UUID documentId,
        String department,
        Instant dateFrom,
        Instant dateTo
) {

    /** Convenience factory — matches all documents. */
    public static MetadataFilter none() {
        return new MetadataFilter(null, null, null, null);
    }

    /** True when at least one filter field is non-null. */
    public boolean hasFilters() {
        return documentId != null || department != null
                || dateFrom != null || dateTo != null;
    }
}
