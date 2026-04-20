-- V1: Documents table
-- Tracks every file that has been (or is being) ingested into the vector store.

CREATE TABLE documents (
    id              UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id       VARCHAR(100) NOT NULL,
    file_name       VARCHAR(500) NOT NULL,
    content_type    VARCHAR(100),
    file_size_bytes BIGINT,

    -- SHA-256 hash of raw file bytes — used to deduplicate re-uploads
    content_hash    VARCHAR(64)  NOT NULL UNIQUE,

    -- Ingestion lifecycle state
    status          VARCHAR(50)  NOT NULL DEFAULT 'UPLOADED'
                        CHECK (status IN ('UPLOADED','PARSING','CHUNKING','EMBEDDING','INDEXING','INDEXED','FAILED')),
    error_message   TEXT,

    -- Arbitrary JSON metadata (author, source URL, department, tags, etc.)
    metadata        JSONB,

    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    indexed_at      TIMESTAMPTZ
);

CREATE INDEX idx_documents_tenant_status ON documents (tenant_id, status);
CREATE INDEX idx_documents_hash          ON documents (content_hash);
CREATE INDEX idx_documents_tenant_date   ON documents (tenant_id, created_at DESC);
