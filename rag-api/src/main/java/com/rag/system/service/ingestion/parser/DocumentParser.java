package com.rag.system.service.ingestion.parser;

import java.io.InputStream;

/**
 * Strategy interface for document parsers.
 * Each implementation handles one or more file formats and extracts plain text.
 *
 * Implementations:
 *  - TikaDocumentParser   → auto-detect (PDF, DOCX, HTML, PPTX, XLSX, …)
 *  - PdfBoxDocumentParser → PDF only, with fine-grained page/table control
 *  - PlainTextParser      → .txt, .md, .csv
 */
public interface DocumentParser {

    /**
     * Parse the input stream and return the extracted plain text.
     *
     * @param inputStream raw file bytes
     * @param fileName    original filename (used to infer format if needed)
     * @return extracted plain text
     */
    String parse(InputStream inputStream, String fileName);

    /**
     * Returns true if this parser can handle the given filename/extension.
     */
    boolean supports(String fileName);
}
