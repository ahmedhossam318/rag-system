package com.rag.system.common.util;

/**
 * Utility for estimating token counts without calling the OpenAI API.
 *
 * Uses the rule-of-thumb: ~4 characters per token for English text.
 * For accurate counting, use OpenAiTokenizer from langchain4j (available in rag-api).
 */
public final class TokenCounter {

    private static final double CHARS_PER_TOKEN = 4.0;

    private TokenCounter() {}

    /**
     * Rough estimate of the number of tokens in a string.
     * Good enough for budget checks and logging. Not for billing.
     *
     * @param text input text
     * @return estimated token count
     */
    public static int estimate(String text) {
        if (text == null || text.isEmpty()) return 0;
        return (int) Math.ceil(text.length() / CHARS_PER_TOKEN);
    }

    /**
     * Check whether a text fits within a token budget.
     *
     * @param text        the text to check
     * @param maxTokens   the budget limit
     * @return true if the text fits within the budget
     */
    public static boolean fitsInBudget(String text, int maxTokens) {
        return estimate(text) <= maxTokens;
    }

    /**
     * Truncate text to approximately fit within a token budget.
     * Truncates on a word boundary where possible.
     *
     * @param text      input text
     * @param maxTokens the target token limit
     * @return truncated text
     */
    public static String truncateToTokens(String text, int maxTokens) {
        int maxChars = (int) (maxTokens * CHARS_PER_TOKEN);
        if (text.length() <= maxChars) return text;

        String truncated = text.substring(0, maxChars);
        int lastSpace = truncated.lastIndexOf(' ');
        return (lastSpace > maxChars * 0.8)
                ? truncated.substring(0, lastSpace) + "…"
                : truncated + "…";
    }
}
