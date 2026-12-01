-- 매뉴얼 목록·버전 기록과 로컬 PDF 저장에 필요한 메타데이터를 추가합니다.
ALTER TABLE manuals
    ADD COLUMN created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN deleted_at DATETIME NULL;

ALTER TABLE manual_versions
    ADD COLUMN original_file_name VARCHAR(255) NULL,
    ADD COLUMN storage_key VARCHAR(512) NULL,
    ADD COLUMN file_size_bytes BIGINT NULL,
    ADD COLUMN content_type VARCHAR(100) NULL,
    ADD COLUMN created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN uploaded_by INT NULL,
    ADD KEY idx_manual_versions_uploaded_by (uploaded_by),
    ADD CONSTRAINT fk_manual_versions_uploaded_by
        FOREIGN KEY (uploaded_by) REFERENCES users (id);
