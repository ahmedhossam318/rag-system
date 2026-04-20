package com.rag.system.integration;

import com.rag.system.service.ingestion.DocumentIngestionService;
import com.rag.system.common.exception.DocumentProcessingException;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.qdrant.QdrantContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for DocumentIngestionService using Testcontainers.
 *
 * Spins up a real Qdrant container — no mocks, no external dependencies.
 * Uses AllMiniLmL6V2EmbeddingModel (local ONNX) so no API key is needed.
 *
 * Requires the following test dependency in rag-api/pom.xml:
 *   <dependency>
 *     <groupId>dev.langchain4j</groupId>
 *     <artifactId>langchain4j-embeddings-all-minilm-l6-v2</artifactId>
 *     <scope>test</scope>
 *   </dependency>
 */
@Testcontainers
class DocumentIngestionIntegrationTest {

    private static final String COLLECTION = "integration-test";

    @Container
    static final QdrantContainer qdrant = new QdrantContainer("qdrant/qdrant:v1.9.2");

    DocumentIngestionService ingestionService;

    @BeforeEach
    void setUp() {
        EmbeddingModel embeddingModel = new AllMiniLmL6V2EmbeddingModel();
        QdrantEmbeddingStore store = QdrantEmbeddingStore.builder()
                .host(qdrant.getHost())
                .port(qdrant.getMappedPort(6334))
                .collectionName(COLLECTION)
                .build();
        EmbeddingStoreIngestor ingestor = EmbeddingStoreIngestor.builder()
                .documentSplitter(DocumentSplitters.recursive(256, 20))
                .embeddingModel(embeddingModel)
                .embeddingStore(store)
                .build();
        ingestionService = new DocumentIngestionService(ingestor);
    }

    @Test
    void ingestTextFile_returnsPositiveChunkCount() throws IOException {
        Path tmp = Files.createTempFile("doc-", ".txt");
        Files.writeString(tmp, "Spring Boot makes it easy to create stand-alone, production-grade Spring-based Applications.");

        int chunks = ingestionService.ingestFile(tmp, "spring.txt");

        assertThat(chunks).isGreaterThanOrEqualTo(1);
        Files.deleteIfExists(tmp);
    }

    @Test
    void ingestDirectory_processesAllFiles() throws IOException {
        Path dir = Files.createTempDirectory("rag-docs-");
        Files.writeString(dir.resolve("doc1.txt"), "Document one content about Java.");
        Files.writeString(dir.resolve("doc2.txt"), "Document two content about Spring.");

        int chunks = ingestionService.ingestDirectory(dir);

        assertThat(chunks).isGreaterThanOrEqualTo(2);
        dir.toFile().deleteOnExit();
    }

    @Test
    void ingestMissingFile_throwsDocumentProcessingException() {
        assertThatThrownBy(() ->
                ingestionService.ingestFile(Path.of("/nonexistent/file.pdf"), "file.pdf"))
                .isInstanceOf(DocumentProcessingException.class)
                .hasMessageContaining("File not found");
    }
}
