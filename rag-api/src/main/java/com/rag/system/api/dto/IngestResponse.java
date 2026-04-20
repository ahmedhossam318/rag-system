package com.rag.system.api.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Response body for document ingestion endpoints.
 * HTTP 202 Accepted — actual indexing happens asynchronously.
 */
public record IngestResponse(
        UUID documentId,
        String fileName,
        int chunksIngested,
        String status,
        Instant timestamp
) {
    /** Used by async upload — indexing in progress. */
    public static IngestResponse accepted(UUID documentId, String fileName) {
        return new IngestResponse(documentId, fileName, 0, "ACCEPTED", Instant.now());
    }

    /** Used by ingest-path (synchronous) and integration tests. */
    public static IngestResponse success(String fileName, int chunks) {
        return new IngestResponse(null, fileName, chunks, "INDEXED", Instant.now());
    }
}
