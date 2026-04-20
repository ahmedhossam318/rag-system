package com.rag.system.service.ingestion;

import com.rag.system.common.exception.EmbeddingException;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Wrapper around LangChain4j's EmbeddingModel with Resilience4j protection.
 *
 * @CircuitBreaker — opens after 50% failure rate in a 10-call sliding window;
 *   waits 30 seconds before allowing half-open probe calls.
 * @Retry — retries up to 3 times with 2-second wait on IOException or HttpException.
 *
 * Both annotations target the "openai" instance defined in application.yml under
 * resilience4j.circuitbreaker/retry.instances.openai.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

    private final EmbeddingModel embeddingModel;

    /**
     * Embed a single text string.
     *
     * @param text the text to embed
     * @return a float vector (dim=1536 for text-embedding-3-small)
     */
    @CircuitBreaker(name = "openai", fallbackMethod = "embedFallback")
    @Retry(name = "openai")
    public Embedding embed(String text) {
        try {
            Response<Embedding> response = embeddingModel.embed(text);
            log.debug("Embedded text ({} chars) → vector dim={}", text.length(),
                    response.content().vector().length);
            return response.content();
        } catch (Exception ex) {
            throw new EmbeddingException("Failed to embed text: " + ex.getMessage(), ex);
        }
    }

    /**
     * Embed a batch of TextSegments.
     * LangChain4j sends them in a single API call where possible.
     *
     * @param segments list of chunks to embed
     * @return list of Embedding objects in the same order as input
     */
    @CircuitBreaker(name = "openai", fallbackMethod = "embedAllFallback")
    @Retry(name = "openai")
    public List<Embedding> embedAll(List<TextSegment> segments) {
        try {
            Response<List<Embedding>> response = embeddingModel.embedAll(segments);
            log.debug("Batch embedded {} segments", segments.size());
            return response.content();
        } catch (Exception ex) {
            throw new EmbeddingException(
                    "Batch embedding failed for " + segments.size() + " segments: " + ex.getMessage(), ex);
        }
    }

    // ── Circuit breaker fallbacks ────────────────────────────────────────────

    public Embedding embedFallback(String text, Throwable ex) {
        log.error("Embedding circuit breaker open — cannot embed text ({})", ex.getMessage());
        throw new EmbeddingException(
                "Embedding service unavailable (circuit breaker open): " + ex.getMessage(), ex);
    }

    public List<Embedding> embedAllFallback(List<TextSegment> segments, Throwable ex) {
        log.error("Embedding circuit breaker open — cannot embed {} segments ({})",
                segments.size(), ex.getMessage());
        throw new EmbeddingException(
                "Embedding service unavailable (circuit breaker open): " + ex.getMessage(), ex);
    }
}
