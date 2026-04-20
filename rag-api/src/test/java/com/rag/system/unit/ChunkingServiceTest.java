package com.rag.system.unit;

import com.rag.system.service.ingestion.DocumentChunkingService;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for DocumentChunkingService.
 * No external dependencies — pure logic tests.
 */
class ChunkingServiceTest {

    DocumentChunkingService chunkingService;

    @BeforeEach
    void setUp() {
        chunkingService = new DocumentChunkingService();
    }

    @Test
    void split_shortDocument_returnsSingleChunk() {
        Document doc = Document.from("This is a short document.", Metadata.from("source", "test.txt"));

        List<TextSegment> chunks = chunkingService.split(doc);

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).text()).contains("short document");
    }

    @Test
    void split_longDocument_returnsMultipleChunks() {
        // ~3000 words should produce multiple 512-token chunks
        String longText = "word ".repeat(3000);
        Document doc = Document.from(longText, Metadata.from("source", "long.txt"));

        List<TextSegment> chunks = chunkingService.split(doc);

        assertThat(chunks.size()).isGreaterThan(1);
    }

    @Test
    void split_inheritsSourceMetadata() {
        Document doc = Document.from("Some content.", Metadata.from("source", "my-doc.pdf"));

        List<TextSegment> chunks = chunkingService.split(doc);

        assertThat(chunks).isNotEmpty();
        // LangChain4j propagates metadata to segments
        chunks.forEach(chunk ->
                assertThat(chunk.metadata().getString("source")).isEqualTo("my-doc.pdf"));
    }

    @Test
    void countTokens_estimatesReasonably() {
        // "hello world" is ~2 tokens
        int count = chunkingService.countTokens("hello world");
        assertThat(count).isBetween(1, 5);
    }

    @Test
    void countTokens_emptyString_returnsZero() {
        assertThat(chunkingService.countTokens("")).isEqualTo(0);
    }
}
