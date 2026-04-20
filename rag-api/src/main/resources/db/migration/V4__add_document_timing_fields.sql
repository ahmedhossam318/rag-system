-- Phase 2: Add processing timing fields to track async ingestion duration
ALTER TABLE documents
    ADD COLUMN IF NOT EXISTS processing_started_at  TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS processing_duration_ms BIGINT;
