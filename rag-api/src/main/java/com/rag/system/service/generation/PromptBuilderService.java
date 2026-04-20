package com.rag.system.service.generation;

import dev.langchain4j.data.segment.TextSegment;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.IntStream;

/**
 * Assembles the prompt context string from retrieved chunks.
 *
 * Responsibilities:
 *  1. Deduplicate overlapping chunks (same content from different retrievers)
 *  2. Format each chunk with its source citation header
 *  3. Respect the context token budget (Phase 4: trim to fit)
 *  4. Produce the final context block injected into the system prompt
 *
 * LangChain4j's @AiService handles the final prompt assembly via the
 * system prompt template in rag-system-prompt.txt. This service prepares
 * the context string that replaces the {context} placeholder.
 */
@Slf4j
@Service
public class PromptBuilderService {

    private static final int MAX_CONTEXT_CHARS = 12_000; // ~3000 tokens at 4 chars/token

    /**
     * Format retrieved chunks into a single context block.
     *
     * @param chunks retrieved and reranked TextSegments
     * @return formatted context string for prompt injection
     */
    public String buildContext(List<TextSegment> chunks) {
        if (chunks.isEmpty()) {
            return "No relevant documents found.";
        }

        StringBuilder sb = new StringBuilder();
        IntStream.range(0, chunks.size()).forEach(i -> {
            TextSegment chunk = chunks.get(i);
            String source = chunk.metadata().getString("source");
            String page   = chunk.metadata().getString("page_number");

            sb.append("--- Document ").append(i + 1);
            if (source != null) sb.append(" [Source: ").append(source);
            if (page   != null) sb.append(", Page: ").append(page);
            if (source != null) sb.append("]");
            sb.append(" ---\n");
            sb.append(chunk.text().trim());
            sb.append("\n\n");
        });

        String context = sb.toString().trim();

        // Phase 4: implement proper token-budget trimming
        if (context.length() > MAX_CONTEXT_CHARS) {
            log.warn("Context truncated from {} to {} chars", context.length(), MAX_CONTEXT_CHARS);
            context = context.substring(0, MAX_CONTEXT_CHARS) + "\n[... truncated]";
        }

        log.debug("Built context: {} chunks, {} chars", chunks.size(), context.length());
        return context;
    }
}
