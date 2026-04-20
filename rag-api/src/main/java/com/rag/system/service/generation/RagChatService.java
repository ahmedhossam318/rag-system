package com.rag.system.service.generation;

import com.rag.system.aiservice.QueryRewriter;
import com.rag.system.aiservice.RagAssistant;
import com.rag.system.infrastructure.cache.SemanticCacheService;
import com.rag.system.service.retrieval.HybridSearchService;
import com.rag.system.service.retrieval.MetadataFilter;
import com.rag.system.service.retrieval.RerankingService;
import dev.langchain4j.data.segment.TextSegment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Full RAG query pipeline (Phase 3 + 4):
 *
 *   1. Check semantic cache — return cached answer if found (Phase 4)
 *   2. Rewrite query    — resolve pronouns / follow-up refs (Phase 3)
 *   3. Hybrid search    — dense + sparse BM25 → RRF (Phase 3)
 *   4. Rerank           — Cohere cross-encoder top-N (Phase 3)
 *   5. Build context    — format chunks with source citations
 *   6. Generate answer  — inject context into RagAssistant user message
 *   7. Cache answer     — store embedding + answer in Redis ZSET (Phase 4)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagChatService {

    @Value("${retrieval.top-k:20}")
    private int topK;

    @Value("${retrieval.rerank.top-n:5}")
    private int rerankTopN;

    private final RagAssistant ragAssistant;
    private final QueryRewriter queryRewriter;
    private final HybridSearchService hybridSearchService;
    private final RerankingService rerankingService;
    private final PromptBuilderService promptBuilderService;
    private final SemanticCacheService semanticCacheService;

    /**
     * Process a user message through the full RAG pipeline.
     *
     * @param sessionId conversation memory key
     * @param message   user question
     * @return grounded answer with source citations
     */
    public String chat(String sessionId, String message) {
        log.debug("RagChatService.chat — session={}", sessionId);

        // ── 1. Semantic cache check ────────────────────────────────────────
        Optional<String> cached = semanticCacheService.get(message);
        if (cached.isPresent()) {
            log.debug("Semantic cache HIT — session={}", sessionId);
            return cached.get();
        }

        // ── 2. Query rewriting ─────────────────────────────────────────────
        String rewrittenQuery;
        try {
            rewrittenQuery = queryRewriter.rewrite("session:" + sessionId, message);
            log.debug("Query rewritten: '{}' → '{}'", message, rewrittenQuery);
        } catch (Exception ex) {
            log.warn("Query rewriting failed, using original: {}", ex.getMessage());
            rewrittenQuery = message;
        }

        // ── 3. Hybrid retrieval ────────────────────────────────────────────
        List<TextSegment> candidates = hybridSearchService.search(
                rewrittenQuery, topK, MetadataFilter.none());

        // ── 4. Reranking ───────────────────────────────────────────────────
        List<TextSegment> reranked = rerankingService.rerank(
                rewrittenQuery, candidates, rerankTopN);

        // ── 5. Build context ───────────────────────────────────────────────
        String context = promptBuilderService.buildContext(reranked);

        // ── 6. Generate answer ─────────────────────────────────────────────
        // Inject retrieved context directly into the user message so that
        // RagAssistant's own ContentRetriever is not invoked (avoids double-retrieval).
        String augmentedMessage = """
                Context from knowledge base:
                %s

                User question: %s""".formatted(context, message);

        String answer = ragAssistant.chat(sessionId, augmentedMessage);

        // ── 7. Cache answer ────────────────────────────────────────────────
        semanticCacheService.put(message, answer);

        return answer;
    }
}
