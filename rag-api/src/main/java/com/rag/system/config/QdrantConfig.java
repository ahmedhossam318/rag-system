package com.rag.system.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Typed configuration properties for Qdrant connection.
 * Values are bound from application.yml under the "qdrant" prefix.
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "qdrant")
public class QdrantConfig {

    /** Qdrant server hostname */
    private String host = "localhost";

    /** gRPC port (used by LangChain4j and the Qdrant Java client) */
    private int grpcPort = 6334;

    /** HTTP REST port (used for health checks and dashboard) */
    private int httpPort = 6333;

    /** Name of the Qdrant collection to store document embeddings */
    private String collectionName = "rag-documents";

    /**
     * Vector dimension — must match the embedding model output.
     * text-embedding-3-small → 1536
     * all-MiniLM-L6-v2       → 384
     */
    private int vectorSize = 1536;
}
