package com.rag.system.service.ingestion.parser;

import com.rag.system.common.exception.DocumentProcessingException;
import lombok.extern.slf4j.Slf4j;
import org.apache.tika.metadata.Metadata;
import org.apache.tika.parser.AutoDetectParser;
import org.apache.tika.sax.BodyContentHandler;
import org.springframework.stereotype.Component;

import java.io.InputStream;

/**
 * Document parser backed by Apache Tika's AutoDetectParser.
 * Handles: PDF, DOCX, XLSX, PPTX, HTML, ODT, RTF, and many more.
 *
 * This is the default/primary parser. Falls back to PDFBox for complex PDFs.
 */
@Slf4j
@Component
public class TikaDocumentParser implements DocumentParser {

    private static final int MAX_STRING_LENGTH = -1; // -1 = unlimited

    @Override
    public String parse(InputStream inputStream, String fileName) {
        try {
            BodyContentHandler handler = new BodyContentHandler(MAX_STRING_LENGTH);
            Metadata metadata = new Metadata();
            metadata.set(Metadata.RESOURCE_NAME_KEY, fileName);

            AutoDetectParser parser = new AutoDetectParser();
            parser.parse(inputStream, handler, metadata);

            String text = handler.toString().trim();
            log.debug("Tika parsed '{}' → {} characters", fileName, text.length());
            return text;

        } catch (Exception ex) {
            throw new DocumentProcessingException(
                    "Tika failed to parse '" + fileName + "': " + ex.getMessage(), ex);
        }
    }

    @Override
    public boolean supports(String fileName) {
        // Tika is the catch-all — it supports everything
        return true;
    }
}
