package com.rag.system.service.retrieval;

import dev.langchain4j.data.segment.TextSegment;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Cross-encoder reranking — second-pass scoring of retrieved chunks.
 *
 * When COHERE_API_KEY is set: calls Cohere Rerank API for accurate relevance scoring.
 * When blank: falls back to truncation (returns top-N in original order).
 *
 * A @CircuitBreaker wraps the Cohere call so a Cohere outage doesn't break the
 * entire RAG pipeline — the fallback truncates the candidate list instead.
 */
@Slf4j
@Service
public class RerankingService {

    @Value("${cohere.api-key:}")
    private String cohereApiKey;

    /**
     * Rerank candidates by relevance to the query.
     *
     * @param query      the user question (or rewritten query)
     * @param candidates chunks from the first-pass retriever (typically top-20)
     * @param topN       how many to keep after reranking
     * @return reranked and trimmed list
     */
    @CircuitBreaker(name = "cohere", fallbackMethod = "rerankFallback")
    public List<TextSegment> rerank(String query, List<TextSegment> candidates, int topN) {
        if (candidates.size() <= topN) {
            log.debug("Reranking skipped — {} candidates <= topN={}", candidates.size(), topN);
            return candidates;
        }

        if (cohereApiKey == null || cohereApiKey.isBlank()) {
            log.debug("Cohere API key not set — using pass-through reranking");
            return candidates.subList(0, topN);
        }

        return rerankWithCohere(query, candidates, topN);
    }

    private List<TextSegment> rerankWithCohere(String query, List<TextSegment> candidates, int topN) {
        try {
            // Build Cohere reranker via langchain4j-cohere
            dev.langchain4j.model.cohere.CohereRerank reranker =
                    dev.langchain4j.model.cohere.CohereRerank.builder()
                            .apiKey(cohereApiKey)
                            .modelName("rerank-english-v3.0")
                            .maxChunksPerDoc(10)
                            .build();

            List<String> texts = candidates.stream()
                    .map(TextSegment::text)
                    .toList();

            var result = reranker.rerank(query, texts, topN, true);

            return result.results().stream()
                    .map(ranked -> candidates.get(ranked.index()))
                    .toList();

        } catch (Exception ex) {
            log.warn("Cohere reranking failed, falling back to truncation: {}", ex.getMessage());
            return candidates.subList(0, Math.min(topN, candidates.size()));
        }
    }

    /** Circuit breaker fallback — used when Cohere is unavailable. */
    public List<TextSegment> rerankFallback(String query, List<TextSegment> candidates,
                                            int topN, Throwable ex) {
        log.warn("Reranking circuit breaker open ({}), using pass-through", ex.getMessage());
        return candidates.subList(0, Math.min(topN, candidates.size()));
    }
}
