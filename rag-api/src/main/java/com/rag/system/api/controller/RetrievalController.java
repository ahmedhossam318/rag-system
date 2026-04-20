package com.rag.system.api.controller;

import com.rag.system.service.retrieval.HybridSearchService;
import com.rag.system.service.retrieval.MetadataFilter;
import com.rag.system.service.retrieval.RetrievalService;
import dev.langchain4j.data.segment.TextSegment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Debug endpoint for testing retrieval results.
 * Lets developers inspect exactly what chunks would be injected into the LLM context.
 *
 * GET /api/v1/retrieval/test?query=...&topK=5&hybrid=false
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/retrieval")
@RequiredArgsConstructor
public class RetrievalController {

    private final RetrievalService retrievalService;
    private final HybridSearchService hybridSearchService;

    /**
     * Test retrieval for a query and return matching chunks with metadata.
     *
     * @param query  the search query
     * @param topK   number of chunks to return (default 5)
     * @param hybrid use hybrid (dense + sparse) search when true; dense-only when false
     * @return list of matching chunks with their text and metadata
     *
     * Example:
     *   curl "http://localhost:8080/api/v1/retrieval/test?query=What+is+RAG&hybrid=true&topK=5"
     */
    @GetMapping("/test")
    public List<ChunkDebugResponse> testRetrieval(
            @RequestParam String query,
            @RequestParam(defaultValue = "5") int topK,
            @RequestParam(defaultValue = "false") boolean hybrid) {

        log.info("Retrieval test — query='{}', topK={}, hybrid={}", query, topK, hybrid);

        List<TextSegment> chunks = hybrid
                ? hybridSearchService.search(query, topK, MetadataFilter.none())
                : retrievalService.retrieve(query);

        return chunks.stream()
                .map(chunk -> new ChunkDebugResponse(
                        chunk.text(),
                        chunk.metadata().toMap()
                ))
                .toList();
    }

    record ChunkDebugResponse(String text, Map<String, Object> metadata) {}
}
