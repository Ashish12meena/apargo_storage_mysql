-- The entities map these columns as VARCHAR, and Hibernate refuses to start when the types differ.

ALTER TABLE idempotency_record
    MODIFY COLUMN request_hash VARCHAR(64) NOT NULL;

ALTER TABLE media
    MODIFY COLUMN checksum_sha256   VARCHAR(64) NULL,
    MODIFY COLUMN upload_session_id VARCHAR(36) NULL;

ALTER TABLE upload_session
    MODIFY COLUMN id VARCHAR(36) NOT NULL;
