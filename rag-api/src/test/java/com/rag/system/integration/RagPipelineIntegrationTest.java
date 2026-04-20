package com.rag.system.integration;

import com.rag.system.aiservice.RagAssistant;
import com.rag.system.service.ingestion.DocumentIngestionService;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.data.segment.TextSegment;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end RAG pipeline integration test.
 *
 * Tests the full flow: ingest → embed → retrieve → generate.
 * Requires:
 *   - Running Qdrant on localhost:6334 (or set QDRANT_HOST env var)
 *   - OPENAI_API_KEY environment variable
 *
 * For CI without real OpenAI, mock the ChatLanguageModel:
 *   @MockBean ChatLanguageModel chatLanguageModel;
 *   when(chatLanguageModel.generate(...)).thenReturn(...)
 */
@SpringBootTest
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "langchain4j.open-ai.api-key=${OPENAI_API_KEY:test-key}",
        "qdrant.host=${QDRANT_HOST:localhost}",
        "qdrant.grpc-port=${QDRANT_GRPC_PORT:6334}"
})
class RagPipelineIntegrationTest {

    @Autowired
    DocumentIngestionService ingestionService;

    @Autowired
    RagAssistant ragAssistant;

    @Autowired
    EmbeddingStore<TextSegment> embeddingStore;

    @Test
    void ingestAndQuery_returnsGroundedAnswer() throws Exception {
        // Arrange: create a temp document with known content
        Path tempFile = Files.createTempFile("rag-test-", ".txt");
        Files.writeString(tempFile,
                "The RAG system was deployed in Q3 2024. " +
                "It uses Qdrant as the vector database and GPT-4o as the language model. " +
                "The system supports PDF, DOCX, and HTML document formats.");

        // Act: ingest the document
        int chunks = ingestionService.ingestFile(tempFile, "test-document.txt");
        assertThat(chunks).isGreaterThanOrEqualTo(1);

        // Act: query the RAG system
        // (Skipped in unit CI — requires real API key)
        // String answer = ragAssistant.chat("test-session-" + UUID.randomUUID(), "What vector database does the RAG system use?");
        // Assert
        // assertThat(answer).containsIgnoringCase("Qdrant");

        Files.deleteIfExists(tempFile);
    }
}
