package com.rag.system.common.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Utility methods for text chunking.
 * Used by DocumentChunkingService as a fallback / supplement to LangChain4j splitters.
 */
public final class ChunkingUtils {

    private ChunkingUtils() {}

    /**
     * Split text into fixed-size character windows with overlap.
     * Splits on whitespace boundaries to avoid cutting words.
     *
     * @param text        the full document text
     * @param chunkSize   target chunk size in characters
     * @param overlap     overlap between consecutive chunks in characters
     * @return list of text chunks
     */
    public static List<String> splitWithOverlap(String text, int chunkSize, int overlap) {
        if (text == null || text.isBlank()) return List.of();
        if (chunkSize <= 0) throw new IllegalArgumentException("chunkSize must be > 0");
        if (overlap < 0 || overlap >= chunkSize) throw new IllegalArgumentException(
                "overlap must be >= 0 and < chunkSize");

        List<String> chunks = new ArrayList<>();
        int start = 0;

        while (start < text.length()) {
            int end = Math.min(start + chunkSize, text.length());

            // Extend to word boundary if not at end
            if (end < text.length()) {
                int nextSpace = text.indexOf(' ', end);
                if (nextSpace != -1 && nextSpace - end < 50) {
                    end = nextSpace;
                }
            }

            chunks.add(text.substring(start, end).trim());
            start = end - overlap;
        }

        return chunks;
    }

    /**
     * Compute SHA-256 hex digest of a string.
     * Used for document deduplication.
     *
     * @param content the file content as a string
     * @return 64-character hex string
     */
    public static String sha256(String content) {
        try {
            java.security.MessageDigest digest =
                    java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }

    /**
     * Remove excessive whitespace, normalize line endings.
     * Useful before chunking to reduce noise in embeddings.
     *
     * @param text raw extracted text
     * @return cleaned text
     */
    public static String normalize(String text) {
        if (text == null) return "";
        return text
                .replaceAll("\r\n", "\n")        // Windows line endings
                .replaceAll("[ \\t]+", " ")       // Multiple spaces/tabs → single space
                .replaceAll("\n{3,}", "\n\n")      // 3+ blank lines → 2
                .trim();
    }
}
