package com.rag.system.api.controller;

import com.rag.system.api.dto.DocumentStatusResponse;
import com.rag.system.api.dto.IngestResponse;
import com.rag.system.domain.model.Document;
import com.rag.system.domain.model.DocumentStatus;
import com.rag.system.domain.repository.DocumentRepository;
import com.rag.system.service.ingestion.DocumentIngestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentIngestionService ingestionService;
    private final DocumentRepository documentRepository;

    /**
     * POST /api/v1/documents/upload
     *
     * Upload a document (PDF, DOCX, TXT, HTML…).
     * Returns 202 Accepted immediately — indexing happens asynchronously.
     * Poll GET /{id}/status to track progress.
     *
     * Example:
     *   curl -X POST http://localhost:8080/api/v1/documents/upload \
     *        -F "file=@my-document.pdf"
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IngestResponse> upload(@RequestParam("file") MultipartFile file)
            throws IOException {

        String fileName = file.getOriginalFilename() != null
                ? file.getOriginalFilename() : "unknown";
        log.info("Upload request — file='{}', size={} bytes", fileName, file.getSize());

        // Persist a Document entity so the client has an ID to poll
        Document document = Document.builder()
                .tenantId("default")
                .fileName(fileName)
                .contentType(file.getContentType())
                .fileSizeBytes(file.getSize())
                .contentHash(UUID.randomUUID().toString()) // placeholder until parsed
                .status(DocumentStatus.UPLOADED)
                .createdAt(Instant.now())
                .updatedAt(Instant.now())
                .build();
        document = documentRepository.save(document);

        // Write to temp file and dispatch async
        Path tempFile = Files.createTempFile("rag-upload-", "-" + fileName);
        file.transferTo(tempFile);

        // Fire and forget — temp file will be deleted by the async pipeline when done
        final Document savedDocument = document;
        final Path tempPath = tempFile;
        ingestionService.ingestAsync(savedDocument, tempPath)
                .whenComplete((v, ex) -> {
                    try { Files.deleteIfExists(tempPath); } catch (Exception ignored) {}
                });

        return ResponseEntity
                .status(HttpStatus.ACCEPTED)
                .body(IngestResponse.accepted(document.getId(), fileName));
    }

    /**
     * GET /api/v1/documents/{id}/status
     *
     * Poll the ingestion status of a document.
     * Statuses: UPLOADED → PARSING → CHUNKING → EMBEDDING → INDEXING → INDEXED | FAILED
     *
     * Example:
     *   curl http://localhost:8080/api/v1/documents/{id}/status
     */
    @GetMapping("/{id}/status")
    public ResponseEntity<DocumentStatusResponse> getStatus(@PathVariable UUID id) {
        Document document = documentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Document not found: " + id));

        DocumentStatusResponse response = new DocumentStatusResponse(
                document.getId(),
                document.getFileName(),
                document.getStatus(),
                document.getErrorMessage(),
                document.getChunks().size(),
                document.getCreatedAt(),
                document.getIndexedAt()
        );

        return ResponseEntity.ok(response);
    }

    /**
     * POST /api/v1/documents/ingest-path?path=...
     *
     * Ingest a file already on the server filesystem by its absolute path.
     * Synchronous — returns 200 with chunk count when done.
     *
     * Example:
     *   curl -X POST "http://localhost:8080/api/v1/documents/ingest-path?path=/docs/report.pdf"
     */
    @PostMapping("/ingest-path")
    public ResponseEntity<IngestResponse> ingestByPath(@RequestParam String path) {
        Path filePath = Path.of(path);
        log.info("Ingest-by-path request — path='{}'", filePath);

        int chunks = ingestionService.ingestFile(filePath, filePath.getFileName().toString());
        return ResponseEntity.ok(IngestResponse.success(filePath.getFileName().toString(), chunks));
    }
}
