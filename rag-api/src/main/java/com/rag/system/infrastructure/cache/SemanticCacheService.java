package com.rag.system.infrastructure.cache;

import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Semantic query cache backed by Redis.
 *
 * Layout:
 *   rag:cache:emb:{hash}   → float[] embedding of the cached question (binary)
 *   rag:cache:ans:{hash}   → String answer
 *   rag:cache:index        → ZSET (score=timestamp, member=hash) — bounded to max-entries
 *
 * On GET: embed question → scan ZSET for recent hashes → load embeddings →
 *          compute cosine similarity → return answer if similarity ≥ threshold.
 *
 * On PUT: embed question → store emb + answer → add to ZSET → trim ZSET.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticCacheService {

    private static final String KEY_EMB    = "rag:cache:emb:";
    private static final String KEY_ANS    = "rag:cache:ans:";
    private static final String KEY_INDEX  = "rag:cache:index";

    @Value("${cache.semantic.similarity-threshold:0.97}")
    private double similarityThreshold;

    @Value("${cache.semantic.max-entries:1000}")
    private int maxEntries;

    @Value("${cache.semantic.ttl-hours:24}")
    private long ttlHours;

    private final EmbeddingModel embeddingModel;
    private final RedisTemplate<String, Object> redisTemplate;

    /**
     * Look up a cached answer via semantic similarity.
     *
     * @param question the user's raw question
     * @return cached answer if a semantically similar question was previously answered
     */
    public Optional<String> get(String question) {
        try {
            float[] queryEmbedding = embed(question);

            // Fetch the most recent maxEntries hashes from the ZSET
            Set<Object> hashes = redisTemplate.opsForZSet()
                    .reverseRange(KEY_INDEX, 0, maxEntries - 1);

            if (hashes == null || hashes.isEmpty()) {
                return Optional.empty();
            }

            for (Object hashObj : hashes) {
                String hash = hashObj.toString();
                Object embBytes = redisTemplate.opsForValue().get(KEY_EMB + hash);
                if (embBytes == null) continue;

                float[] cachedEmbedding = deserializeEmbedding((byte[]) embBytes);
                double similarity = cosineSimilarity(queryEmbedding, cachedEmbedding);

                if (similarity >= similarityThreshold) {
                    Object answer = redisTemplate.opsForValue().get(KEY_ANS + hash);
                    if (answer != null) {
                        log.debug("Semantic cache HIT (similarity={:.3f}) for: '{}'",
                                similarity, question.length() > 60
                                        ? question.substring(0, 60) + "…" : question);
                        return Optional.of(answer.toString());
                    }
                }
            }

        } catch (Exception ex) {
            log.warn("Semantic cache GET failed, proceeding without cache: {}", ex.getMessage());
        }

        return Optional.empty();
    }

    /**
     * Store a question-answer pair in the semantic cache.
     *
     * @param question the user's question
     * @param answer   the LLM-generated answer
     */
    public void put(String question, String answer) {
        try {
            float[] embedding = embed(question);
            String hash = hashQuestion(question);
            Duration ttl = Duration.ofHours(ttlHours);

            // Store embedding as binary blob
            redisTemplate.opsForValue().set(KEY_EMB + hash, serializeEmbedding(embedding), ttl);
            // Store answer as string
            redisTemplate.opsForValue().set(KEY_ANS + hash, answer, ttl);
            // Add to recency index (score = current epoch seconds)
            redisTemplate.opsForZSet().add(KEY_INDEX, hash,
                    (double) System.currentTimeMillis() / 1000);
            // Trim ZSET to maxEntries (remove oldest entries beyond the cap)
            redisTemplate.opsForZSet().removeRange(KEY_INDEX, 0, -(maxEntries + 1));

            log.debug("Cached answer for: '{}'",
                    question.length() > 60 ? question.substring(0, 60) + "…" : question);

        } catch (Exception ex) {
            log.warn("Semantic cache PUT failed: {}", ex.getMessage());
        }
    }

    // ── Helpers ─────────────────────────────────────────────────────────────

    private float[] embed(String text) {
        return embeddingModel.embed(text).content().vector();
    }

    private String hashQuestion(String question) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
            byte[] hash = md.digest(question.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            return Integer.toHexString(question.hashCode());
        }
    }

    private byte[] serializeEmbedding(float[] embedding) {
        ByteBuffer buf = ByteBuffer.allocate(Float.BYTES * embedding.length);
        for (float v : embedding) buf.putFloat(v);
        return buf.array();
    }

    private float[] deserializeEmbedding(byte[] bytes) {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        float[] embedding = new float[bytes.length / Float.BYTES];
        for (int i = 0; i < embedding.length; i++) embedding[i] = buf.getFloat();
        return embedding;
    }

    double cosineSimilarity(float[] a, float[] b) {
        if (a.length != b.length) return 0.0;
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot   += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0 ? 0 : dot / denom;
    }
}
