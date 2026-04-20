package com.rag.system.domain.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity representing a single text chunk from an ingested document.
 * Each chunk has a corresponding vector stored in Qdrant (referenced by qdrantId).
 * Maps to the "document_chunks" table (created by Flyway V2 migration).
 */
@Entity
@Table(name = "document_chunks", indexes = {
    @Index(name = "idx_chunks_document", columnList = "document_id"),
    @Index(name = "idx_chunks_qdrant",   columnList = "qdrant_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DocumentChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    /** Position of this chunk within the document (0-based) */
    @Column(name = "chunk_index", nullable = false)
    private Integer chunkIndex;

    /** Raw text content of this chunk */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    /** Number of tokens in this chunk (estimated using OpenAiTokenizer) */
    @Column(name = "token_count")
    private Integer tokenCount;

    /** Source page number (if the document parser could determine it) */
    @Column(name = "page_number")
    private Integer pageNumber;

    /** The UUID assigned to this chunk's vector in Qdrant */
    @Column(name = "qdrant_id", length = 100)
    private String qdrantId;

    @Column(name = "created_at", nullable = false, updatable = false)
    @Builder.Default
    private Instant createdAt = Instant.now();
}
