package com.rag.system;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/**
 * Smoke test — verifies the Spring context loads successfully.
 *
 * Requires a running Qdrant instance (start with: docker compose up -d qdrant)
 * and OPENAI_API_KEY set in the environment.
 *
 * For CI without external dependencies, see DocumentIngestionServiceTest
 * which uses Testcontainers to spin up Qdrant automatically.
 */
@SpringBootTest
@ActiveProfiles("dev")
@TestPropertySource(properties = {
        "langchain4j.open-ai.api-key=${OPENAI_API_KEY:test-key-placeholder}",
        "qdrant.host=localhost",
        "qdrant.grpc-port=6334"
})
class RagApplicationTests {

    @Test
    void contextLoads() {
        // If this passes, all beans (LangChain4j, Qdrant, @AiService proxy) wired correctly
    }
}
