package com.rag.system.service.retrieval;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Facade over LangChain4j's ContentRetriever.
 *
 * Phase 1: delegates directly to EmbeddingStoreContentRetriever (dense vector search).
 * Phase 3: replaced by HybridSearchService (dense + sparse + RRF + reranking).
 *
 * Used by the debug endpoint GET /api/v1/retrieval/test to inspect raw chunks
 * without going through LLM generation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetrievalService {

    private final ContentRetriever contentRetriever;

    /**
     * Retrieve the top-K most relevant chunks for a query.
     *
     * @param query the user question (raw, not rewritten)
     * @return list of retrieved TextSegments with relevance scores
     */
    public List<TextSegment> retrieve(String query) {
        log.debug("Retrieving chunks for query: '{}'", query);
        List<Content> contents = contentRetriever.retrieve(Query.from(query));
        List<TextSegment> segments = contents.stream()
                .map(Content::textSegment)
                .toList();
        log.debug("Retrieved {} chunks for query '{}'", segments.size(), query);
        return segments;
    }
}
