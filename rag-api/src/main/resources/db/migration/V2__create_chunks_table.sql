-- V2: Document chunks table
-- Stores metadata about each text chunk produced during ingestion.
-- The actual vector is stored in Qdrant; this table holds the bridge record.

CREATE TABLE document_chunks (
    id            UUID     PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id   UUID     NOT NULL REFERENCES documents (id) ON DELETE CASCADE,
    chunk_index   INTEGER  NOT NULL,
    content       TEXT     NOT NULL,
    token_count   INTEGER,
    page_number   INTEGER,

    -- UUID of the corresponding vector in Qdrant
    qdrant_id     VARCHAR(100),

    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_chunks_document ON document_chunks (document_id);
CREATE INDEX idx_chunks_qdrant   ON document_chunks (qdrant_id);
CREATE INDEX idx_chunks_page     ON document_chunks (document_id, page_number);
