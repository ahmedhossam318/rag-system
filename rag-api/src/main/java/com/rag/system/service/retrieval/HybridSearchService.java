package com.rag.system.service.retrieval;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingStore;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.grpc.Points.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/**
 * Hybrid retrieval: dense cosine similarity + sparse BM25, merged with RRF.
 *
 * Dense:  Qdrant ANN search on named vector "text"
 * Sparse: Qdrant sparse vector search on "text-sparse" (IDF/BM25)
 * RRF:    score = Σ 1/(k + rank_i), k=60 — standard fusion constant
 *
 * Why hybrid? Dense alone misses exact keyword matches (product codes, IDs).
 * Sparse alone misses semantic synonyms. Combined they cover both failure modes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HybridSearchService {

    @Value("${retrieval.rrf.k:60}")
    private int rrfK;

    @Value("${retrieval.top-k:20}")
    private int candidateK;

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final QdrantClient qdrantClient;

    @Value("${qdrant.collection-name:rag-documents}")
    private String collectionName;

    /**
     * Hybrid search with optional metadata filter.
     *
     * @param query  user question (should be rewritten before calling)
     * @param topK   number of results to return after RRF fusion
     * @param filter optional metadata filter; use MetadataFilter.none() to skip
     * @return ranked list of TextSegments
     */
    public List<TextSegment> search(String query, int topK, MetadataFilter filter) {
        Embedding queryEmbedding = embeddingModel.embed(query).content();

        // ── Dense leg ─────────────────────────────────────────────────────
        List<EmbeddingMatch<TextSegment>> denseMatches =
                embeddingStore.findRelevant(queryEmbedding, candidateK);

        // ── Sparse leg (BM25) ─────────────────────────────────────────────
        List<EmbeddingMatch<TextSegment>> sparseMatches = sparseSearch(query, candidateK, filter);

        // ── RRF fusion ────────────────────────────────────────────────────
        List<TextSegment> fusedResults = rrfMerge(denseMatches, sparseMatches, topK);

        log.debug("HybridSearch '{}' → {} results (dense={}, sparse={})",
                query, fusedResults.size(), denseMatches.size(), sparseMatches.size());
        return fusedResults;
    }

    /** Overload without filter for backwards compatibility. */
    public List<TextSegment> search(String query, int topK) {
        return search(query, topK, MetadataFilter.none());
    }

    // ── Sparse search ──────────────────────────────────────────────────────

    private List<EmbeddingMatch<TextSegment>> sparseSearch(
            String query, int topK, MetadataFilter filter) {
        try {
            SparseVector sparseVector = buildSparseVector(query);

            SearchPoints.Builder builder = SearchPoints.newBuilder()
                    .setCollectionName(collectionName)
                    .setSparseIndices(sparseVector.getIndices())
                    .setVectorName("text-sparse")
                    .setLimit(topK)
                    .setWithPayload(WithPayloadSelector.newBuilder().setEnable(true).build());

            // Add floats for sparse values
            sparseVector.getValuesList().forEach(builder::addVector);

            if (filter != null && filter.hasFilters()) {
                builder.setFilter(buildQdrantFilter(filter));
            }

            List<ScoredPoint> points = qdrantClient.searchAsync(builder.build()).get();

            return points.stream()
                    .map(p -> {
                        String text = p.getPayloadOrDefault("text", null) != null
                                ? p.getPayload().get("text").getStringValue() : "";
                        TextSegment segment = TextSegment.from(text);
                        return new EmbeddingMatch<>(p.getScore(), p.getId().toString(), null, segment);
                    })
                    .collect(Collectors.toList());

        } catch (ExecutionException | InterruptedException e) {
            log.warn("Sparse search failed, falling back to dense-only: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * Tokenize query into TF-weighted sparse vector for BM25 scoring.
     * Index = hash of term mod 2^16, value = term frequency weight.
     */
    private SparseVector buildSparseVector(String query) {
        String[] tokens = query.toLowerCase()
                .replaceAll("[^a-z0-9\\s]", "")
                .split("\\s+");

        Map<Integer, Float> termFreq = new LinkedHashMap<>();
        for (String token : tokens) {
            if (token.isBlank()) continue;
            int index = Math.abs(token.hashCode()) % 65536;
            termFreq.merge(index, 1.0f, Float::sum);
        }

        SparseIndices.Builder indices = SparseIndices.newBuilder();
        List<Float> values = new ArrayList<>();
        termFreq.forEach((idx, freq) -> {
            indices.addData(idx);
            values.add(freq);
        });

        SparseVector.Builder sv = SparseVector.newBuilder()
                .setIndices(indices.build());
        values.forEach(sv::addValues);
        return sv.build();
    }

    private Filter buildQdrantFilter(MetadataFilter filter) {
        Filter.Builder f = Filter.newBuilder();
        if (filter.documentId() != null) {
            f.addMust(Condition.newBuilder()
                    .setField(FieldCondition.newBuilder()
                            .setKey("documentId")
                            .setMatch(Match.newBuilder()
                                    .setKeyword(filter.documentId().toString())
                                    .build())
                            .build())
                    .build());
        }
        if (filter.department() != null) {
            f.addMust(Condition.newBuilder()
                    .setField(FieldCondition.newBuilder()
                            .setKey("department")
                            .setMatch(Match.newBuilder()
                                    .setKeyword(filter.department())
                                    .build())
                            .build())
                    .build());
        }
        return f.build();
    }

    // ── RRF fusion ─────────────────────────────────────────────────────────

    private List<TextSegment> rrfMerge(
            List<EmbeddingMatch<TextSegment>> dense,
            List<EmbeddingMatch<TextSegment>> sparse,
            int topK) {

        Map<String, Double> scores    = new LinkedHashMap<>();
        Map<String, TextSegment> docs = new LinkedHashMap<>();

        for (int rank = 0; rank < dense.size(); rank++) {
            EmbeddingMatch<TextSegment> match = dense.get(rank);
            String key = match.embedded().text();
            scores.merge(key, 1.0 / (rrfK + rank + 1), Double::sum);
            docs.put(key, match.embedded());
        }

        for (int rank = 0; rank < sparse.size(); rank++) {
            EmbeddingMatch<TextSegment> match = sparse.get(rank);
            String key = match.embedded().text();
            scores.merge(key, 1.0 / (rrfK + rank + 1), Double::sum);
            docs.put(key, match.embedded());
        }

        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .limit(topK)
                .map(e -> docs.get(e.getKey()))
                .toList();
    }
}
