package com.rag.system.api.dto;

/**
 * Optional metadata that can be submitted alongside a document upload.
 * Sent as a form field alongside the multipart file.
 *
 * Example:
 *   curl -X POST /api/v1/documents/upload \
 *        -F "file=@report.pdf" \
 *        -F "tenantId=acme" \
 *        -F "department=finance" \
 *        -F "tags=q3,annual-report"
 */
public record DocumentUploadRequest(

        /** Tenant identifier for multi-tenancy (Phase 5) */
        String tenantId,

        /** Optional department tag for metadata filtering */
        String department,

        /** Comma-separated tags for filtering */
        String tags
) {
    public String resolvedTenantId() {
        return (tenantId != null && !tenantId.isBlank()) ? tenantId : "default";
    }
}
