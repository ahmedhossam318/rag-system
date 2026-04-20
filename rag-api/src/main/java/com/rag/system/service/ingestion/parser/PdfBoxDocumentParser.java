package com.rag.system.service.ingestion.parser;

import com.rag.system.common.exception.DocumentProcessingException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.InputStream;

/**
 * PDF-only parser using Apache PDFBox.
 * Use this instead of Tika when you need:
 *  - Per-page text extraction (access to page number metadata)
 *  - Better handling of complex multi-column layouts
 *  - Table extraction with structural awareness
 *
 * Phase 2: wire this into DocumentChunkingService for page-aware chunking.
 */
@Slf4j
@Component
public class PdfBoxDocumentParser implements DocumentParser {

    @Override
    public String parse(InputStream inputStream, String fileName) {
        try (PDDocument document = PDDocument.load(inputStream)) {
            PDFTextStripper stripper = new PDFTextStripper();
            // Sort by position so text reads naturally top-to-bottom, left-to-right
            stripper.setSortByPosition(true);

            String text = stripper.getText(document).trim();
            log.debug("PDFBox parsed '{}' — {} pages, {} characters",
                    fileName, document.getNumberOfPages(), text.length());
            return text;

        } catch (Exception ex) {
            throw new DocumentProcessingException(
                    "PDFBox failed to parse '" + fileName + "': " + ex.getMessage(), ex);
        }
    }

    /**
     * Extract text page-by-page. Returns array indexed by page number (1-based).
     * Phase 2: used by DocumentChunkingService to attach page numbers to chunks.
     */
    public String[] parseByPage(InputStream inputStream, String fileName) {
        try (PDDocument document = PDDocument.load(inputStream)) {
            int pageCount = document.getNumberOfPages();
            String[] pages = new String[pageCount + 1]; // 1-based index

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);

            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages[page] = stripper.getText(document).trim();
            }

            log.debug("PDFBox extracted {} pages from '{}'", pageCount, fileName);
            return pages;

        } catch (Exception ex) {
            throw new DocumentProcessingException(
                    "PDFBox page-by-page parse failed for '" + fileName + "'", ex);
        }
    }

    @Override
    public boolean supports(String fileName) {
        return fileName != null && fileName.toLowerCase().endsWith(".pdf");
    }
}
