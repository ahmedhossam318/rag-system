package com.rag.system.domain.repository;

import com.rag.system.domain.model.Document;
import com.rag.system.domain.model.DocumentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByContentHash(String contentHash);

    List<Document> findByTenantIdAndStatus(String tenantId, DocumentStatus status);

    List<Document> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    boolean existsByContentHash(String contentHash);

    @Query("SELECT d FROM Document d WHERE d.tenantId = :tenantId AND d.status = 'INDEXED' ORDER BY d.indexedAt DESC")
    List<Document> findIndexedByTenantId(String tenantId);
}
