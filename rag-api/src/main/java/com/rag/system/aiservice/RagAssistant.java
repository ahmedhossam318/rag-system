package com.rag.system.aiservice;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;

/**
 * LangChain4j @AiService — the entire RAG chain is wired here declaratively.
 *
 * Spring Boot auto-configuration (langchain4j-spring-boot-starter) detects this
 * interface and creates a proxy bean that injects:
 *   - ChatLanguageModel      (from langchain4j-open-ai-spring-boot-starter)
 *   - EmbeddingModel         (from langchain4j-open-ai-spring-boot-starter)
 *   - ContentRetriever       (our EmbeddingStoreContentRetriever bean in LangChain4jConfig)
 *   - ChatMemoryProvider     (our MessageWindowChatMemory bean in LangChain4jConfig)
 */
@AiService
public interface RagAssistant {

    /**
     * Chat with the RAG assistant.
     *
     * @param sessionId   per-user conversation memory key (keep consistent across turns)
     * @param userMessage the user's question
     * @return grounded answer with citations
     */
    @SystemMessage(fromResource = "prompts/rag-system-prompt.txt")
    String chat(@MemoryId String sessionId, @UserMessage String userMessage);
}
