package com.rag.system.aiservice;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;

/**
 * LangChain4j @AiService for document summarization.
 *
 * Produces a concise summary of a document or a set of retrieved chunks.
 * Used when a user asks "summarize this document" or when displaying
 * a document card in the UI.
 *
 * Phase 2: wire into DocumentIngestionService to generate and store
 * a summary for each indexed document.
 */
@AiService
public interface DocumentSummarizer {

    /**
     * Produce a structured summary of the provided document text.
     *
     * @param documentText full text or relevant excerpts
     * @return a concise 3–5 bullet-point summary
     */
    @SystemMessage(fromResource = "prompts/summarization-prompt.txt")
    @UserMessage("Document text:\n\n{{documentText}}\n\nPlease summarize.")
    String summarize(@UserMessage String documentText);
}
