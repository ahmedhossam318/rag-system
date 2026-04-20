package com.rag.system.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for POST /api/v1/chat
 */
public record ChatRequest(

        @NotBlank(message = "message must not be blank")
        @Size(max = 4000, message = "message must be 4000 characters or fewer")
        String message,

        /**
         * Conversation session ID — keeps chat history across multiple turns.
         * Generate a UUID on the client side and reuse it for the same conversation.
         * If omitted, each call is treated as a new stateless conversation.
         */
        String sessionId
) {
    public String resolvedSessionId() {
        return (sessionId != null && !sessionId.isBlank()) ? sessionId : "default";
    }
}
