package com.rag.system.domain.model;

/**
 * Lifecycle states for a document moving through the ingestion pipeline.
 *
 * State machine:
 *   UPLOADED → PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED
 *                                                            ↓
 *                                                          FAILED  (from any state)
 */
public enum DocumentStatus {

    /** File received and saved, not yet parsed */
    UPLOADED,

    /** Apache Tika is extracting text and metadata */
    PARSING,

    /** Text is being split into overlapping chunks */
    CHUNKING,

    /** Chunks are being sent to the embedding model */
    EMBEDDING,

    /** Embeddings are being written to Qdrant */
    INDEXING,

    /** All chunks are embedded and searchable in Qdrant */
    INDEXED,

    /** An unrecoverable error occurred — see error_message column */
    FAILED
}
