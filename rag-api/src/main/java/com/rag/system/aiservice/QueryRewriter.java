package com.rag.system.aiservice;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.spring.AiService;

/**
 * LangChain4j @AiService for query rewriting.
 *
 * Rewrites ambiguous follow-up questions into standalone search queries by
 * resolving coreferences from the conversation history.
 *
 * Example:
 *   history  = "We were discussing the Qdrant vector database setup"
 *   question = "What port does it use?"
 *   output   = "What port does the Qdrant vector database use?"
 */
@AiService
public interface QueryRewriter {

    @SystemMessage(fromResource = "prompts/query-rewriter-prompt.txt")
    String rewrite(
            @V("history") String history,
            @V("question") String question
    );
}
