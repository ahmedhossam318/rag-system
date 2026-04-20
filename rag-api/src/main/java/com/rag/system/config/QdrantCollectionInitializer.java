package com.rag.system.config;

import io.qdrant.client.QdrantClient;
import io.qdrant.client.QdrantGrpcClient;
import io.qdrant.client.grpc.Collections.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Ensures the Qdrant collection exists with the correct vector configuration
 * before the application starts serving requests.
 *
 * Phase 3 change: Named vector config — dense "text" (cosine, 1536-dim) +
 * sparse "text-sparse" (IDF modifier for BM25 hybrid search).
 *
 * IMPORTANT: If a collection was previously created with unnamed vectors
 * (Phase 1), it must be deleted and recreated for hybrid search to work.
 * Drop it with: DELETE http://localhost:6333/collections/rag-documents
 */
@Slf4j
@Component
public class QdrantCollectionInitializer implements ApplicationRunner {

    @Value("${qdrant.host:localhost}")
    private String host;

    @Value("${qdrant.grpc-port:6334}")
    private int grpcPort;

    @Value("${qdrant.collection-name:rag-documents}")
    private String collectionName;

    @Value("${qdrant.vector-size:1536}")
    private int vectorSize;

    @Override
    public void run(ApplicationArguments args) throws ExecutionException, InterruptedException {
        try (QdrantClient client = new QdrantClient(
                QdrantGrpcClient.newBuilder(host, grpcPort, false).build())) {

            boolean exists = client.listCollectionsAsync().get()
                    .stream()
                    .anyMatch(c -> c.getName().equals(collectionName));

            if (!exists) {
                createCollection(client);
            } else {
                log.info("Qdrant collection '{}' already exists — skipping creation", collectionName);
            }
        }
    }

    private void createCollection(QdrantClient client) throws ExecutionException, InterruptedException {
        // Dense named vector: "text" — used for semantic similarity search
        VectorParams denseParams = VectorParams.newBuilder()
                .setSize(vectorSize)
                .setDistance(Distance.Cosine)
                .build();

        // Sparse named vector: "text-sparse" — used for BM25 keyword search
        SparseVectorParams sparseParams = SparseVectorParams.newBuilder()
                .setModifier(Modifier.Idf)   // IDF modifier enables true BM25 scoring
                .build();

        CreateCollection request = CreateCollection.newBuilder()
                .setCollectionName(collectionName)
                .setVectorsConfig(VectorsConfig.newBuilder()
                        .setParamsMap(VectorsConfigMap.newBuilder()
                                .putAllMap(Map.of("text", denseParams))
                                .build())
                        .build())
                .setSparseVectorsConfig(SparseVectorConfig.newBuilder()
                        .putMap("text-sparse", sparseParams)
                        .build())
                .build();

        client.createCollectionAsync(request).get();

        log.info("Qdrant collection '{}' created — dense 'text' (size={}, Cosine) + sparse 'text-sparse' (IDF/BM25)",
                collectionName, vectorSize);
    }
}
