package com.rag.system.api.controller;

import com.rag.system.api.dto.ChatRequest;
import com.rag.system.api.dto.ChatResponse;
import com.rag.system.service.generation.RagChatService;
import com.rag.system.service.generation.StreamingChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@Slf4j
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final RagChatService ragChatService;
    private final StreamingChatService streamingChatService;

    /**
     * POST /api/v1/chat
     *
     * Synchronous RAG chat — returns the complete answer once generated.
     * Full pipeline: cache → rewrite → hybrid search → rerank → generate.
     *
     * Example:
     *   curl -X POST http://localhost:8080/api/v1/chat \
     *        -H "Content-Type: application/json" \
     *        -d '{"message":"What is RAG?","sessionId":"user-123"}'
     */
    @PostMapping
    public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        String sessionId = request.resolvedSessionId();
        log.debug("Chat request — session={}", sessionId);

        String answer = ragChatService.chat(sessionId, request.message());
        return ResponseEntity.ok(ChatResponse.of(answer, sessionId));
    }

    /**
     * POST /api/v1/chat/stream
     *
     * Streaming RAG chat — returns tokens as Server-Sent Events.
     * The client receives tokens immediately as the LLM generates them.
     *
     * SSE event types:
     *   event: token  — one LLM output token
     *   event: done   — generation complete (data: [DONE])
     *
     * Example:
     *   curl -X POST http://localhost:8080/api/v1/chat/stream \
     *        -H "Content-Type: application/json" \
     *        -d '{"message":"Explain the system","sessionId":"s1"}' \
     *        --no-buffer
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@Valid @RequestBody ChatRequest request) {
        String sessionId = request.resolvedSessionId();
        log.debug("Streaming chat request — session={}", sessionId);
        return streamingChatService.stream(sessionId, request.message());
    }
}
