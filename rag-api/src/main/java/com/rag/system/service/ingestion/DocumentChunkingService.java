package com.rag.system.service.ingestion;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.openai.OpenAiTokenizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

import static dev.langchain4j.model.openai.OpenAiModelName.GPT_3_5_TURBO;

/**
 * Splits a LangChain4j Document into overlapping TextSegments (chunks).
 *
 * Strategy:
 *  - Recursive character splitter: tries to split on paragraphs, then sentences,
 *    then words — preserving semantic boundaries as much as possible.
 *  - 512 token chunks with 50-token overlap for context continuity.
 *  - Token counting uses OpenAI's cl100k tokenizer (same as text-embedding-3-small).
 *
 * Phase 3 upgrade: switch to SemanticDocumentSplitter (groups by meaning shift).
 */
@Slf4j
@Service
public class DocumentChunkingService {

    private static final int CHUNK_SIZE_TOKENS    = 512;
    private static final int OVERLAP_TOKENS       = 50;

    private final DocumentSplitter splitter;

    public DocumentChunkingService() {
        this.splitter = DocumentSplitters.recursive(
                CHUNK_SIZE_TOKENS,
                OVERLAP_TOKENS,
                new OpenAiTokenizer(GPT_3_5_TURBO)
        );
    }

    /**
     * Split a document into chunks ready for embedding.
     *
     * @param document LangChain4j Document with text and metadata
     * @return list of TextSegments, each with inherited document metadata
     */
    public List<TextSegment> split(Document document) {
        List<TextSegment> segments = splitter.split(document);
        log.debug("Split document '{}' into {} chunks (size={}, overlap={})",
                document.metadata().getString("source"),
                segments.size(),
                CHUNK_SIZE_TOKENS,
                OVERLAP_TOKENS);
        return segments;
    }

    /**
     * Estimate token count for a string using the OpenAI cl100k tokenizer.
     * Used to verify chunks fit within the embedding model's context window.
     */
    public int countTokens(String text) {
        return new OpenAiTokenizer(GPT_3_5_TURBO).estimateTokenCountInText(text);
    }
}
