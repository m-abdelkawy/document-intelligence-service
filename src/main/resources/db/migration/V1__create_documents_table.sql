CREATE TABLE documents
(
    id                UUID PRIMARY KEY,
    title             VARCHAR(255) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type      VARCHAR(100) NOT NULL,
    file_size_bytes   BIGINT       NOT NULL,
    storage_key       VARCHAR(512),
    status            VARCHAR(32)  NOT NULL,
    failure_reason    TEXT,
    version           BIGINT       NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ  NOT NULL,
    updated_at        TIMESTAMPTZ  NOT NULL,

    CONSTRAINT chk_documents_title_not_blank CHECK (length(trim(title)) > 0),
    CONSTRAINT chk_documents_filename_not_blank CHECK (length(trim(original_filename)) > 0),
    CONSTRAINT chk_documents_file_size_non_negative CHECK (file_size_bytes >= 0),
    CONSTRAINT chk_documents_status_valid CHECK (
        status in ('UPLOADED', 'PROCESSING', 'PROCESSED', 'FAILED')
    ),
    CONSTRAINT chk_documents_failure_reason_only_when_failed CHECK (
        failure_reason IS NULL OR status = 'FAILED'
    )
);

CREATE INDEX idx_documents_status_created_at ON documents (status, created_at DESC);
