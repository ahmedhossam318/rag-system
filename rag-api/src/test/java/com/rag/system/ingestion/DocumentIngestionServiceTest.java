package com.rag.system.ingestion;

import com.rag.system.service.ingestion.DocumentIngestionService;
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

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration test for DocumentIngestionService.
 *
 * Uses:
 * - Testcontainers to spin up a real Qdrant instance
 * - AllMiniLmL6V2EmbeddingModel (local ONNX, no API key needed)
 *
 * Add this dependency to rag-api/pom.xml for local embeddings in tests:
 *   <dependency>
 *     <groupId>dev.langchain4j</groupId>
 *     <artifactId>langchain4j-embeddings-all-minilm-l6-v2</artifactId>
 *     <scope>test</scope>
 *   </dependency>
 */
@Testcontainers
class DocumentIngestionServiceTest {

    static final String COLLECTION = "test-collection";
    static final int VECTOR_SIZE = 384; // AllMiniLmL6V2 produces 384-dim vectors

    @Container
    static QdrantContainer qdrant = new QdrantContainer("qdrant/qdrant:v1.9.2");

    DocumentIngestionService ingestionService;

    @BeforeEach
    void setUp() throws Exception {
        EmbeddingModel embeddingModel = new AllMiniLmL6V2EmbeddingModel();

        QdrantEmbeddingStore store = QdrantEmbeddingStore.builder()
                .host(qdrant.getHost())
                .port(qdrant.getMappedPort(6334))
                .collectionName(COLLECTION)
                .build();

        // Create collection via REST (Testcontainers Qdrant module may handle this)
        EmbeddingStoreIngestor ingestor = EmbeddingStoreIngestor.builder()
                .documentSplitter(DocumentSplitters.recursive(256, 30))
                .embeddingModel(embeddingModel)
                .embeddingStore(store)
                .build();

        ingestionService = new DocumentIngestionService(ingestor);
    }

    @Test
    void ingestTextFile_succeeds() throws Exception {
        Path tmpFile = Files.createTempFile("test-doc-", ".txt");
        Files.writeString(tmpFile,
                "Spring Boot is a Java framework for building production-ready applications. " +
                "It provides auto-configuration and embedded servers. " +
                "LangChain4j is a Java port of the Python LangChain library.");

        int chunks = ingestionService.ingestFile(tmpFile, "test.txt");
        assertThat(chunks).isGreaterThanOrEqualTo(1);

        Files.deleteIfExists(tmpFile);
    }

    @Test
    void ingestNonExistentFile_throwsDocumentProcessingException() {
        Path missing = Path.of("/tmp/does-not-exist.pdf");
        assertThatThrownBy(() -> ingestionService.ingestFile(missing, "missing.pdf"))
                .hasMessageContaining("File not found");
    }
}
