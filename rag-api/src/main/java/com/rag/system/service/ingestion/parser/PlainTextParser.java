package com.rag.system.service.ingestion.parser;

import com.rag.system.common.exception.DocumentProcessingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Lightweight parser for plain text files: .txt, .md, .csv, .json, .yaml.
 * No external library needed — just reads the bytes as UTF-8.
 */
@Slf4j
@Component
public class PlainTextParser implements DocumentParser {

    private static final Set<String> SUPPORTED_EXTENSIONS =
            Set.of(".txt", ".md", ".markdown", ".csv", ".json", ".yaml", ".yml");

    @Override
    public String parse(InputStream inputStream, String fileName) {
        try {
            String text = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8).trim();
            log.debug("PlainTextParser parsed '{}' → {} characters", fileName, text.length());
            return text;
        } catch (Exception ex) {
            throw new DocumentProcessingException(
                    "Failed to read text file '" + fileName + "': " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean supports(String fileName) {
        if (fileName == null) return false;
        String lower = fileName.toLowerCase();
        return SUPPORTED_EXTENSIONS.stream().anyMatch(lower::endsWith);
    }
}
