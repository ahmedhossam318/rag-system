package com.rag.system.api.dto;

import com.rag.system.domain.model.DocumentStatus;

import java.time.Instant;
import java.util.UUID;

/**
 * Response body for GET /api/v1/documents/{id}/status
 * Lets the client poll ingestion progress for async uploads (Phase 2).
 */
public record DocumentStatusResponse(
        UUID id,
        String fileName,
        DocumentStatus status,
        String errorMessage,
        Integer chunkCount,
        Instant createdAt,
        Instant indexedAt
) {
}
