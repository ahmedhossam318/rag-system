package com.rag.system.infrastructure.vectorstore;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingMatch;
import dev.langchain4j.store.embedding.EmbeddingStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Thin adapter over LangChain4j's QdrantEmbeddingStore.
 *
 * Isolates the rest of the application from the LangChain4j vector store API,
 * making it easy to swap out Qdrant for another vector DB (pgvector, Weaviate)
 * by changing only this class.
 *
 * Phase 3: extend with metadata filter support and batch upsert optimisation.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QdrantVectorStoreAdapter {

    private final EmbeddingStore<TextSegment> embeddingStore;

    /**
     * Store a single embedding + its corresponding text segment.
     *
     * @param embedding the float vector produced by the embedding model
     * @param segment   the text chunk with metadata (source, page, documentId)
     * @return the ID assigned to this vector in Qdrant
     */
    public String store(Embedding embedding, TextSegment segment) {
        String id = embeddingStore.add(embedding, segment);
        log.debug("Stored embedding — qdrantId={}, source={}",
                id, segment.metadata().getString("source"));
        return id;
    }

    /**
     * Store multiple embeddings in a single batch request to Qdrant.
     * More efficient than individual stores for bulk ingestion.
     *
     * @param embeddings list of float vectors
     * @param segments   corresponding text segments (same order as embeddings)
     */
    public void storeBatch(List<Embedding> embeddings, List<TextSegment> segments) {
        embeddingStore.addAll(embeddings, segments);
        log.debug("Stored batch of {} embeddings to Qdrant", embeddings.size());
    }

    /**
     * Find the top-K most similar chunks to a query embedding.
     *
     * @param queryEmbedding the embedded query vector
     * @param topK           number of results to return
     * @param minScore       minimum cosine similarity threshold (0.0 – 1.0)
     * @return list of matching segments with their similarity scores
     */
    public List<EmbeddingMatch<TextSegment>> findRelevant(
            Embedding queryEmbedding, int topK, double minScore) {
        return embeddingStore.findRelevant(queryEmbedding, topK, minScore);
    }
}
