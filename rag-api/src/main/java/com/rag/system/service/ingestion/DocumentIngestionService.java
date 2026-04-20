package com.rag.system.service.ingestion;

import com.rag.system.common.exception.DocumentProcessingException;
import com.rag.system.common.util.ChunkingUtils;
import com.rag.system.domain.model.Document;
import com.rag.system.domain.model.DocumentStatus;
import com.rag.system.domain.repository.DocumentRepository;
import com.rag.system.infrastructure.vectorstore.QdrantVectorStoreAdapter;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.data.document.parser.apache.tika.ApacheTikaDocumentParser;
import dev.langchain4j.data.document.loader.FileSystemDocumentLoader;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Async document ingestion pipeline.
 *
 * Stages (each updates Document.status in the database):
 *   PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED
 *
 * A SHA-256 hash of the raw text is computed before ingestion; if a document
 * with the same hash already exists and is INDEXED, ingestion is skipped.
 *
 * The @Async annotation delegates execution to the "ingestionExecutor" virtual-
 * thread pool defined in AsyncConfig, so the HTTP upload thread returns a 202
 * immediately while ingestion runs in the background.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIngestionService {

    private final DocumentRepository documentRepository;
    private final DocumentChunkingService chunkingService;
    private final EmbeddingService embeddingService;
    private final QdrantVectorStoreAdapter vectorStore;

    /**
     * Asynchronously ingest a document.
     *
     * @param document the persisted Document entity (status=UPLOADED)
     * @param filePath path to the uploaded temp file
     */
    @Async("ingestionExecutor")
    @Transactional
    public CompletableFuture<Void> ingestAsync(Document document, Path filePath) {
        Instant start = Instant.now();
        document.setProcessingStartedAt(start);

        try {
            // ── PARSING ────────────────────────────────────────────────────────
            updateStatus(document, DocumentStatus.PARSING);
            if (!Files.exists(filePath)) {
                throw new DocumentProcessingException("File not found: " + filePath);
            }
            dev.langchain4j.data.document.Document langchainDoc =
                    FileSystemDocumentLoader.loadDocument(filePath, new ApacheTikaDocumentParser());
            String rawText = langchainDoc.text();

            // SHA-256 dedup — check if this exact content was already indexed
            String contentHash = ChunkingUtils.sha256(rawText);
            if (documentRepository.existsByContentHash(contentHash)
                    && !document.getContentHash().equals(contentHash)) {
                log.info("Document '{}' is a duplicate (hash={}), skipping ingestion",
                        document.getFileName(), contentHash);
                document.setStatus(DocumentStatus.INDEXED);
                document.setIndexedAt(Instant.now());
                document.setProcessingDurationMs(
                        Instant.now().toEpochMilli() - start.toEpochMilli());
                documentRepository.save(document);
                return CompletableFuture.completedFuture(null);
            }
            document.setContentHash(contentHash);

            // Attach source metadata so the LLM can cite the document
            langchainDoc.metadata().put("source", document.getFileName());
            langchainDoc.metadata().put("documentId", document.getId().toString());

            // ── CHUNKING ───────────────────────────────────────────────────────
            updateStatus(document, DocumentStatus.CHUNKING);
            List<TextSegment> segments = chunkingService.split(langchainDoc);
            log.info("Chunked '{}' into {} segments", document.getFileName(), segments.size());

            // ── EMBEDDING ──────────────────────────────────────────────────────
            updateStatus(document, DocumentStatus.EMBEDDING);
            List<Embedding> embeddings = embeddingService.embedAll(segments);

            // ── INDEXING ───────────────────────────────────────────────────────
            updateStatus(document, DocumentStatus.INDEXING);
            vectorStore.storeBatch(embeddings, segments);

            // ── INDEXED ────────────────────────────────────────────────────────
            document.setStatus(DocumentStatus.INDEXED);
            document.setIndexedAt(Instant.now());
            document.setProcessingDurationMs(
                    Instant.now().toEpochMilli() - start.toEpochMilli());
            documentRepository.save(document);

            log.info("Successfully indexed '{}' ({} chunks, {}ms)",
                    document.getFileName(), segments.size(),
                    document.getProcessingDurationMs());

        } catch (Exception ex) {
            log.error("Ingestion failed for '{}': {}", document.getFileName(), ex.getMessage(), ex);
            document.setStatus(DocumentStatus.FAILED);
            document.setErrorMessage(ex.getMessage());
            document.setProcessingDurationMs(
                    Instant.now().toEpochMilli() - start.toEpochMilli());
            documentRepository.save(document);
        }

        return CompletableFuture.completedFuture(null);
    }

    /**
     * Synchronous ingest used by ingest-path endpoint and integration tests.
     * Does NOT use the async executor — runs in the caller's thread.
     */
    public int ingestFile(Path filePath, String fileName) {
        if (!Files.exists(filePath)) {
            throw new DocumentProcessingException("File not found: " + filePath);
        }

        log.info("Ingesting file '{}' from path '{}'", fileName, filePath);
        try {
            dev.langchain4j.data.document.Document langchainDoc =
                    FileSystemDocumentLoader.loadDocument(filePath, new ApacheTikaDocumentParser());
            langchainDoc.metadata().put("source", fileName);

            List<TextSegment> segments = chunkingService.split(langchainDoc);
            List<Embedding> embeddings = embeddingService.embedAll(segments);
            vectorStore.storeBatch(embeddings, segments);

            log.info("Ingested '{}' ({} chunks)", fileName, segments.size());
            return segments.size();

        } catch (Exception ex) {
            throw new DocumentProcessingException(
                    "Failed to ingest document '" + fileName + "': " + ex.getMessage(), ex);
        }
    }

    /**
     * Ingest all documents in a directory (non-recursive).
     */
    public int ingestDirectory(Path directoryPath) {
        if (!Files.isDirectory(directoryPath)) {
            throw new DocumentProcessingException("Not a directory: " + directoryPath);
        }

        log.info("Ingesting all documents in directory '{}'", directoryPath);
        try {
            List<dev.langchain4j.data.document.Document> documents =
                    FileSystemDocumentLoader.loadDocuments(directoryPath, new ApacheTikaDocumentParser());

            documents.forEach(doc -> {
                String source = doc.metadata().getString("file_name");
                if (source != null) {
                    doc.metadata().put("source", source);
                }
            });

            int total = 0;
            for (dev.langchain4j.data.document.Document doc : documents) {
                List<TextSegment> segments = chunkingService.split(doc);
                List<Embedding> embeddings = embeddingService.embedAll(segments);
                vectorStore.storeBatch(embeddings, segments);
                total += segments.size();
            }

            log.info("Ingested {} documents (~{} total chunks) from '{}'",
                    documents.size(), total, directoryPath);
            return total;

        } catch (Exception ex) {
            throw new DocumentProcessingException(
                    "Failed to ingest directory '" + directoryPath + "': " + ex.getMessage(), ex);
        }
    }

    private void updateStatus(Document document, DocumentStatus status) {
        document.setStatus(status);
        documentRepository.save(document);
        log.debug("Document '{}' status → {}", document.getFileName(), status);
    }
}
