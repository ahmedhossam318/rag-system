package com.rag.system.api.dto;

import java.time.Instant;

/**
 * Response body for POST /api/v1/chat
 */
public record ChatResponse(
        String answer,
        String sessionId,
        Instant timestamp
) {
    public static ChatResponse of(String answer, String sessionId) {
        return new ChatResponse(answer, sessionId, Instant.now());
    }
}
