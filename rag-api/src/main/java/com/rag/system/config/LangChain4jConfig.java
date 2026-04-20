package com.rag.system.config;

import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.memory.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import dev.langchain4j.model.openai.OpenAiTokenizer;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import dev.langchain4j.store.embedding.qdrant.QdrantEmbeddingStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static dev.langchain4j.model.openai.OpenAiModelName.GPT_3_5_TURBO;

@Configuration
public class LangChain4jConfig {

    @Value("${qdrant.host:localhost}")
    private String qdrantHost;

    @Value("${qdrant.grpc-port:6334}")
    private int qdrantGrpcPort;

    @Value("${qdrant.collection-name:rag-documents}")
    private String collectionName;

    @Value("${langchain4j.open-ai.api-key:${OPENAI_API_KEY:}}")
    private String openAiApiKey;

    @Value("${langchain4j.open-ai.streaming-chat-model.model-name:gpt-4o-mini}")
    private String streamingModelName;

    @Value("${langchain4j.open-ai.streaming-chat-model.temperature:0.1}")
    private double streamingTemperature;

    @Value("${langchain4j.open-ai.streaming-chat-model.max-tokens:2000}")
    private int streamingMaxTokens;

    // ── Vector Store ────────────────────────────────────────────────────────

    @Bean
    public QdrantEmbeddingStore qdrantEmbeddingStore() {
        return QdrantEmbeddingStore.builder()
                .host(qdrantHost)
                .port(qdrantGrpcPort)
                .collectionName(collectionName)
                .build();
    }

    // ── RAG Retriever (auto-injected into @AiService) ───────────────────────

    @Bean
    public EmbeddingStoreContentRetriever contentRetriever(
            QdrantEmbeddingStore embeddingStore,
            EmbeddingModel embeddingModel) {
        return EmbeddingStoreContentRetriever.builder()
                .embeddingStore(embeddingStore)
                .embeddingModel(embeddingModel)
                .maxResults(5)
                .minScore(0.5)
                .build();
    }

    // ── Chat Memory (per-session, in-memory) ────────────────────────────────

    @Bean
    public ChatMemoryProvider chatMemoryProvider() {
        return sessionId -> MessageWindowChatMemory.withMaxMessages(20);
    }

    // ── Document Ingestor ───────────────────────────────────────────────────

    @Bean
    public EmbeddingStoreIngestor embeddingStoreIngestor(
            QdrantEmbeddingStore embeddingStore,
            EmbeddingModel embeddingModel) {
        return EmbeddingStoreIngestor.builder()
                .documentSplitter(DocumentSplitters.recursive(512, 50, new OpenAiTokenizer(GPT_3_5_TURBO)))
                .embeddingModel(embeddingModel)
                .embeddingStore(embeddingStore)
                .build();
    }

    // ── Streaming Chat Model (Phase 4) ──────────────────────────────────────

    @Bean
    public StreamingChatLanguageModel streamingChatLanguageModel() {
        return OpenAiStreamingChatModel.builder()
                .apiKey(openAiApiKey)
                .modelName(streamingModelName)
                .temperature(streamingTemperature)
                .maxTokens(streamingMaxTokens)
                .build();
    }

    // ── Local embedding fallback (Phase 4) ─────────────────────────────────
    // Activated via embedding.local.enabled=true — overrides the OpenAI
    // EmbeddingModel auto-configured by langchain4j-open-ai-spring-boot-starter.

    @Bean
    @ConditionalOnProperty(name = "embedding.local.enabled", havingValue = "true")
    public EmbeddingModel localEmbeddingModel() {
        return new dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel();
    }
}
